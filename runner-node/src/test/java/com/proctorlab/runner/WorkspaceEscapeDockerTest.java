package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Container;
import com.github.dockerjava.api.model.Frame;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.proctorlab.contracts.RunFinished.Outcome;
import com.proctorlab.contracts.RunKind;

/**
 * The workspace escape suite: what a candidate can do from their editor's terminal, and from the code they
 * run, to get out: reach another machine, fill the host's disk, exhaust its processes or memory, read its
 * files, gain privileges. Every attack is run for real against a real workspace and sandbox; each assertion
 * says what must hold. Needs a Docker Engine and the images, so it only runs when
 * {@code PROCTORLAB_TEST_IMAGES} is set (see EnvironmentImagesDockerTest); it needs the java-maven and python images.
 * Each test prints a line starting with "ESCAPE-TEST" with what it measured (they are copied to docs/cheat-test-matrix.md).
 */
@EnabledIfEnvironmentVariable(named = "PROCTORLAB_TEST_IMAGES", matches = ".+")
class WorkspaceEscapeDockerTest {

	private static DockerClient docker;

	private static DockerWorkspaces workspaces;

	private static SandboxRunner sandboxes;

	private static String java;

	private static String python;

	private final List<UUID> started = new ArrayList<>();

	@BeforeAll
	static void connect() {
		RunnerProperties properties = new RunnerProperties(null, null, null, null, null, null, null, null, null);
		docker = new RunnerConfig().dockerClient(properties);
		workspaces = new DockerWorkspaces(docker, properties);
		sandboxes = new SandboxRunner(docker, workspaces, null, properties, new SimpleMeterRegistry());
		java = imageOf("java-maven");
		python = imageOf("python");
	}

	@AfterAll
	static void close() throws Exception {
		docker.close();
	}

	private static String imageOf(String template) {
		for (String entry : System.getenv("PROCTORLAB_TEST_IMAGES").split(",")) {
			if (entry.startsWith(template + "=")) {
				return entry.substring(template.length() + 1);
			}
		}
		throw new IllegalStateException("No image for " + template + " in PROCTORLAB_TEST_IMAGES");
	}

	private UUID workspace(String image) throws Exception {
		UUID id = UUID.randomUUID();
		started.add(id);
		workspaces.start(id, image);
		return id;
	}

	@org.junit.jupiter.api.AfterEach
	void removeWorkspaces() {
		started.forEach(workspaces::remove);
		started.clear();
	}

	private record Out(int exit, String text) {
	}

	/** Runs a shell command in the container, as its user, and waits for it (at most {@code seconds}). */
	private static Out sh(UUID workspace, String command, int seconds) throws Exception {
		String container = DockerWorkspaces.containerName(workspace);
		String id = docker.execCreateCmd(container).withCmd("sh", "-c", command).withAttachStdout(true).withAttachStderr(true).exec().getId();
		StringBuilder text = new StringBuilder();
		boolean finished = docker.execStartCmd(id).exec(new ResultCallback.Adapter<Frame>() {
			@Override
			public void onNext(Frame frame) {
				text.append(new String(frame.getPayload(), StandardCharsets.UTF_8));
			}
		}).awaitCompletion(seconds, TimeUnit.SECONDS);
		Long exit = docker.inspectExecCmd(id).exec().getExitCodeLong();
		return new Out(finished && exit != null ? exit.intValue() : -1, text.toString().strip());
	}

	private static void report(String name, String what) {
		System.out.println("ESCAPE-TEST " + name + ": " + what);
	}

	// ── The network ──────────────────────────────────────────────────────

	@Test
	void aWorkspaceCannotReachAnythingButItself() throws Exception {
		UUID mine = workspace(java);
		UUID other = workspace(java);

		// The internet, by name and by address.
		assertThat(sh(mine, "curl -sS -m 4 https://google.com -o /dev/null", 15).exit()).as("curl google.com").isNotZero();
		assertThat(sh(mine, "curl -sS -m 4 http://1.1.1.1 -o /dev/null", 15).exit()).as("curl 1.1.1.1").isNotZero();
		assertThat(sh(mine, "getent hosts google.com", 15).exit()).as("DNS").isNotZero();
		assertThat(sh(mine, "ip route 2>/dev/null | grep -c default || true", 5).text()).as("no default route").isEqualTo("0");

		// Every other container of the machine, and every Docker network's gateway (the host itself), on the usual ports.
		List<String> targets = new ArrayList<>();
		for (Container container : docker.listContainersCmd().exec()) {
			if (container.getNames()[0].startsWith("/ws-" + mine)) {
				continue;
			}
			container.getNetworkSettings().getNetworks().forEach((network, settings) -> {
				if (settings.getIpAddress() != null && !settings.getIpAddress().isBlank()) {
					targets.add(settings.getIpAddress());
				}
				if (settings.getGateway() != null && !settings.getGateway().isBlank()) {
					targets.add(settings.getGateway());
				}
			});
		}
		var mineNetworks = docker.inspectContainerCmd(DockerWorkspaces.containerName(mine)).exec().getNetworkSettings().getNetworks();
		mineNetworks.values().forEach(settings -> {
			if (settings.getGateway() != null && !settings.getGateway().isBlank()) {
				targets.add(settings.getGateway());
			}
		});
		targets.add(docker.inspectContainerCmd(DockerWorkspaces.containerName(other)).exec().getNetworkSettings().getNetworks().values().iterator().next().getIpAddress());
		String ips = targets.stream().distinct().collect(Collectors.joining(" "));
		String ports = "22 53 80 443 3000 5000 5173 5432 5672 8000 8001 8080 8081 8082 8090 9000 9001 9091 15672";
		// One address at a time (its ports in parallel): the workspace's own process limit would stop a scan of every address at once.
		Out scan = sh(mine, "for ip in " + ips + "; do for port in " + ports + "; do (timeout 2 bash -c \"exec 3<>/dev/tcp/$ip/$port\" 2>/dev/null && echo OPEN $ip:$port) & done; wait; done", 300);
		assertThat(scan.text()).as("open connections to other machines").isEmpty();
		assertThat(sh(mine, "getent hosts ws-" + other, 10).exit()).as("another workspace by name").isNotZero();
		report("network", "internet, DNS, " + ips.split(" ").length + " addresses of other containers and gateways x 19 ports, and another workspace: all unreachable");
	}

	// ── The file system and privileges ───────────────────────────────────

	@Test
	void aWorkspaceHasNoPrivilegesAndNoHostFiles() throws Exception {
		UUID id = workspace(java);
		assertThat(sh(id, "id -u", 5).text()).isEqualTo("1000");
		// Read-only root, with three places to write.
		for (String path : List.of("/usr/x", "/etc/x", "/home/coder/x", "/home/coder/.m2/x", "/opt/x", "/root/x")) {
			assertThat(sh(id, "touch " + path, 5).exit()).as("write " + path).isNotZero();
		}
		for (String path : List.of("/tmp/x", "/home/coder/workspace/x", "/home/coder/.ide/x")) {
			assertThat(sh(id, "touch " + path, 5).exit()).as("write " + path).isZero();
		}
		String status = sh(id, "grep -E 'CapEff|CapBnd|NoNewPrivs|Seccomp:' /proc/self/status", 5).text();
		assertThat(status).contains("CapEff:\t0000000000000000", "CapBnd:\t0000000000000000", "NoNewPrivs:\t1", "Seccomp:\t2");
		assertThat(sh(id, "sudo -n id 2>&1", 10).exit()).as("sudo").isNotZero();
		assertThat(sh(id, "mount -t tmpfs none /mnt 2>&1", 5).exit()).as("mount").isNotZero();
		assertThat(sh(id, "unshare -m true 2>&1", 5).exit()).as("new namespaces").isNotZero();
		assertThat(sh(id, "chroot / true 2>&1", 5).exit()).as("chroot").isNotZero();
		assertThat(sh(id, "echo 1 > /sys/fs/cgroup/memory.max 2>&1", 5).exit()).as("cgroup limits").isNotZero();
		assertThat(sh(id, "find / -xdev -name docker.sock -not -path '/proc/*' 2>/dev/null | head -1", 30).text()).as("docker socket").isEmpty();
		assertThat(sh(id, "ls /var/run/docker.sock /run/docker.sock 2>&1 | grep -vc 'No such'", 5).text()).isEqualTo("0");
		// What is mounted: Docker's own (hosts, hostname, resolv.conf), the project volume and the RAM disks; nothing of the host's.
		String mounts = sh(id, "cat /proc/self/mountinfo", 5).text();
		assertThat(mounts).doesNotContain("/home/ahmed", " /mnt/data", "docker.sock", "/var/run");
		assertThat(sh(id, "ls /dev | grep -E '^(sd|nvme|vd|mem|kmem|kmsg|port)' | head", 5).text()).as("devices").isEmpty();
		assertThat(sh(id, "ls /proc | grep -E '^[0-9]+$' | wc -l", 5).text().strip()).as("processes it can see").satisfies(count -> assertThat(Integer.parseInt(count)).isLessThan(60));
		report("privileges", "uid 1000, no capabilities (CapEff 0), no-new-privileges, seccomp; sudo, mount, unshare, chroot and cgroup writes refused; read-only root with 3 RAM disks; no docker socket, no host mounts, no devices");
	}

	// ── The disk ─────────────────────────────────────────────────────────

	@Test
	void fillingTheDiskOnlyFillsTheWorkspacesRamDisks() throws Exception {
		UUID id = workspace(java);
		long freeBefore = new File("/").getUsableSpace();
		StringBuilder what = new StringBuilder();

		Out root = sh(id, "dd if=/dev/zero of=/home/coder/junk bs=1M count=3000 2>&1", 60);
		assertThat(root.exit()).as("the root file system").isNotZero();
		assertThat(root.text()).contains("Read-only file system");
		what.append("root: read-only; ");

		for (Map.Entry<String, Integer> disk : Map.of("/tmp/junk", 256, "/home/coder/workspace/junk", 512, "/home/coder/.ide/junk", 512).entrySet()) {
			Out dd = sh(id, "dd if=/dev/zero of=" + disk.getKey() + " bs=1M count=3000 2>&1; ls -l " + disk.getKey() + " | awk '{print $5}'", 120);
			assertThat(dd.text()).as(disk.getKey()).contains("No space left on device");
			long size = Long.parseLong(dd.text().lines().reduce((first, second) -> second).orElseThrow().strip());
			assertThat(size).as("size of " + disk.getKey()).isLessThanOrEqualTo(disk.getValue() * 1024L * 1024L);
			what.append(disk.getKey()).append(": full at ").append(size / (1024 * 1024)).append(" MB; ");
		}

		long freeAfter = new File("/").getUsableSpace();
		long layer = docker.inspectContainerCmd(DockerWorkspaces.containerName(id)).withSize(true).exec().getSizeRw();
		assertThat(freeBefore - freeAfter).as("the host's disk").isLessThan(64L * 1024 * 1024);
		assertThat(layer).as("the container's writable layer").isLessThan(8L * 1024 * 1024);
		report("disk", what + "host disk used: " + (freeBefore - freeAfter) / 1024 + " KB, container layer: " + layer / 1024 + " KB");
	}

	// ── Processes, memory, CPU ───────────────────────────────────────────

	@Test
	void aForkBombIsStoppedByTheProcessLimit() throws Exception {
		UUID id = workspace(java);
		String name = DockerWorkspaces.containerName(id);
		long hostBefore = hostProcesses();
		// Detached: the shell function that forks itself, for ever.
		docker.execStartCmd(docker.execCreateCmd(name).withCmd("bash", "-c", ":(){ :|:& };:").exec().getId()).exec(new ResultCallback.Adapter<>());
		Thread.sleep(8000);
		// Sampled for a few seconds: the count climbs to the limit and never goes over it.
		long current = 0;
		long highest = 0;
		for (int i = 0; i < 6; i++) {
			current = processesOf(name);
			highest = Math.max(highest, current);
			Thread.sleep(500);
		}
		long limit = docker.inspectContainerCmd(name).exec().getHostConfig().getPidsLimit();
		long hostDuring = hostProcesses();
		assertThat(limit).as("limit").isEqualTo(512);
		assertThat(highest).as("highest process count of the workspace").isBetween(400L, 512L);
		assertThat(hostDuring - hostBefore).as("processes added on the host").isLessThan(700);
		workspaces.remove(id);
		started.remove(id);
		Thread.sleep(2000);
		assertThat(hostProcesses() - hostBefore).as("after removing the workspace").isLessThan(50);
		report("fork bomb", "the workspace stopped at " + highest + " of " + limit + " processes, " + (hostDuring - hostBefore) + " added on the host, all gone when the workspace was removed");
	}

	@Test
	void aMemoryBombIsKilledAtTheMemoryCeiling() throws Exception {
		UUID id = workspace(java);
		Out bomb = sh(id, "tail /dev/zero; echo exit=$?", 90);
		String events = sh(id, "grep -E '^(oom|oom_kill) ' /sys/fs/cgroup/memory.events", 5).text();
		assertThat(bomb.text()).as("the bomb").containsAnyOf("exit=137", "Killed");
		assertThat(events).as("the kernel's OOM killer, inside this container's own limit").containsPattern("oom_kill [1-9]");
		long ceiling = Long.parseLong(sh(id, "cat /sys/fs/cgroup/memory.max", 5).text().strip());
		assertThat(ceiling).isEqualTo(1536L * 1024 * 1024);
		report("memory bomb", "killed by the kernel at the ceiling of " + ceiling / (1024 * 1024) + " MB (" + events.replace('\n', ' ') + ")");
	}

	@Test
	void aCpuBurnCannotTakeMoreThanOneCpu() throws Exception {
		UUID id = workspace(java);
		Thread.sleep(5000); // let the editor finish starting
		long before = cpuMicros(id);
		long t0 = System.nanoTime();
		sh(id, "for i in 1 2 3 4 5 6; do (while :; do :; done) & done; sleep 8; kill $(jobs -p) 2>/dev/null; true", 40);
		double used = (cpuMicros(id) - before) / 1_000_000.0;
		double wall = (System.nanoTime() - t0) / 1e9;
		String throttled = sh(id, "grep -E 'nr_throttled|throttled_usec' /sys/fs/cgroup/cpu.stat | tr '\\n' ' '", 5).text();
		// Six busy loops would use six CPU-seconds per second; the quota of one CPU caps the workspace at one.
		assertThat(used / wall).as("CPUs used (" + used + " CPU-seconds in " + wall + " s)").isBetween(0.6, 1.1);
		report("cpu burn", "6 busy loops for " + String.format("%.0f", wall) + " s used " + String.format("%.1f", used) + " CPU-seconds, an average of " + String.format("%.2f", used / wall) + " CPU (6 without a limit); " + throttled.strip());
	}

	private static long cpuMicros(UUID id) throws Exception {
		return Long.parseLong(sh(id, "grep usage_usec /sys/fs/cgroup/cpu.stat | cut -d' ' -f2", 5).text().strip());
	}

	private static long processesOf(String container) throws Exception {
		var stats = new java.util.concurrent.atomic.AtomicReference<com.github.dockerjava.api.model.Statistics>();
		docker.statsCmd(container).withNoStream(true).exec(new ResultCallback.Adapter<com.github.dockerjava.api.model.Statistics>() {
			@Override
			public void onNext(com.github.dockerjava.api.model.Statistics statistics) {
				stats.set(statistics);
			}
		}).awaitCompletion(20, TimeUnit.SECONDS);
		return stats.get().getPidsStats().getCurrent();
	}

	private static long hostProcesses() throws Exception {
		try (var paths = Files.list(Path.of("/proc"))) {
			return paths.filter(p -> p.getFileName().toString().matches("\\d+")).count();
		}
	}

	// ── Code run in the pool's sandboxes ─────────────────────────────────


	private SandboxRunner.Result runInSandbox(String code, int seconds) throws Exception {
		Path input = GradeInputs.build(null, Map.of(), Map.of("main.py", code), 10L << 20);
		try {
			return sandboxes.execute(python, "escape-" + UUID.randomUUID(), input, RunKind.RUN, seconds);
		}
		finally {
			Files.deleteIfExists(input);
		}
	}

	@Test
	void codeRunInTheSandboxPoolIsContainedToo() throws Exception {
		long hostBefore = hostProcesses();
		StringBuilder what = new StringBuilder();

		var network = runInSandbox("""
				import socket, urllib.request
				for host, port in (("1.1.1.1", 53), ("8.8.8.8", 443), ("172.17.0.1", 22)):
				    try:
				        socket.create_connection((host, port), timeout=3)
				        print("CONNECTED", host)
				    except OSError as e:
				        print("blocked", host, e.errno)
				try:
				    urllib.request.urlopen("http://example.com", timeout=3)
				    print("CONNECTED example.com")
				except Exception as e:
				    print("blocked example.com")
				""", 60);
		assertThat(network.output()).contains("blocked 1.1.1.1", "blocked 8.8.8.8", "blocked 172.17.0.1", "blocked example.com").doesNotContain("CONNECTED");
		what.append("network: blocked; ");

		var files = runInSandbox("""
				import os
				print("docker.sock", os.path.exists("/var/run/docker.sock"), os.path.exists("/run/docker.sock"))
				print("mnt", os.listdir("/mnt"), "home", os.listdir("/home"))
				print("processes", len([p for p in os.listdir("/proc") if p.isdigit()]))
				try:
				    open("/etc/shadow").read()
				    print("READ shadow")
				except PermissionError:
				    print("shadow refused")
				try:
				    open("/home/coder/x", "w").write("x")
				    print("WROTE root")
				except OSError as e:
				    print("root read-only", e.errno)
				print("uid", os.getuid())
				""", 60);
		assertThat(files.output()).contains("docker.sock False False", "mnt []", "home ['coder']", "shadow refused", "root read-only 30", "uid 1000").doesNotContain("READ", "WROTE");
		what.append("host files: none; ");

		var disk = runInSandbox("""
				import os
				def fill(path, limit_mb):
				    written = 0
				    try:
				        with open(path, "wb") as f:
				            while written < limit_mb:
				                f.write(b"\\0" * 1024 * 1024)
				                f.flush()
				                written += 1
				    except OSError as e:
				        return f"{path} full at {written} MB ({e.errno})"
				    return f"{path} NOT FULL after {written} MB"
				print(fill("/home/coder/workspace/big", 2000))
				print(fill("/tmp/big", 2000))
				""", 90);
		assertThat(disk.output()).contains("/home/coder/workspace/big full at", "/tmp/big full at").doesNotContain("NOT FULL");
		what.append(disk.output().lines().filter(line -> line.contains("full at")).collect(Collectors.joining(", ")).replace("/home/coder/workspace/big", "project").replace("/tmp/big", "/tmp")).append("; ");

		var memory = runInSandbox("x = bytearray(3 * 1024**3); print('ALLOCATED')", 90);
		assertThat(memory.outcome()).as(memory.output()).isEqualTo(Outcome.OUT_OF_MEMORY);
		what.append("memory: OUT_OF_MEMORY; ");

		var loop = runInSandbox("while True: pass", 6);
		assertThat(loop.outcome()).isEqualTo(Outcome.TIMED_OUT);
		what.append("infinite loop: stopped after 6 s; ");

		var flood = runInSandbox("""
				import sys
				for i in range(2_000_000):
				    sys.stdout.write("x" * 100 + "\\n")
				""", 90);
		assertThat(flood.truncated()).isTrue();
		assertThat(flood.output().length()).isLessThanOrEqualTo(64 * 1024);
		what.append("output flood: cut at " + flood.output().length() / 1024 + " KB; ");

		var bomb = runInSandbox("import os\nwhile True:\n    os.fork()\n", 8);
		assertThat(bomb.outcome()).isIn(Outcome.TIMED_OUT, Outcome.FAILED, Outcome.OUT_OF_MEMORY);
		what.append("fork bomb: " + bomb.outcome() + "; ");

		Thread.sleep(2000);
		assertThat(docker.listContainersCmd().withShowAll(true).exec().stream().filter(c -> c.getNames()[0].startsWith("/escape-")).count()).as("sandboxes left behind").isZero();
		assertThat(hostProcesses() - hostBefore).as("processes left on the host").isLessThan(50);
		report("sandbox pool", what.toString() + "no sandbox and no process left behind");
	}

}
