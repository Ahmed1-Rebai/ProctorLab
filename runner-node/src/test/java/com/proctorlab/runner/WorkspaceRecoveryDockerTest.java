package com.proctorlab.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.proctorlab.contracts.WorkspaceLost;

/**
 * A workspace that was lost comes back from its autosave: the runner notices that its container stopped or vanished, and starts
 * a new one with the files of the last archive. Needs a Docker Engine and an image, so it only runs when
 * {@code PROCTORLAB_TEST_IMAGES} is set (see EnvironmentImagesDockerTest); it uses the python image.
 */
@EnabledIfEnvironmentVariable(named = "PROCTORLAB_TEST_IMAGES", matches = ".+")
class WorkspaceRecoveryDockerTest {

	private DockerClient docker;

	private DockerWorkspaces workspaces;

	private WorkspaceWatcher watcher;

	private final List<WorkspaceLost> lost = new CopyOnWriteArrayList<>();

	private final UUID id = UUID.randomUUID();

	private String image;

	@BeforeEach
	void connect() {
		RunnerProperties properties = new RunnerProperties(null, null, null, null, null, null, null, null, null);
		docker = new RunnerConfig().dockerClient(properties);
		workspaces = new DockerWorkspaces(docker, properties);
		watcher = new WorkspaceWatcher(docker, workspaces, lost::add).start();
		for (String entry : System.getenv("PROCTORLAB_TEST_IMAGES").split(",")) {
			if (entry.startsWith("python=")) {
				image = entry.substring("python=".length());
			}
		}
		org.junit.jupiter.api.Assumptions.assumeTrue(image != null, "No python image in PROCTORLAB_TEST_IMAGES");
	}

	@AfterEach
	void clean() throws Exception {
		workspaces.remove(id);
		watcher.close();
		docker.close();
	}

	private String sh(String command) throws Exception {
		String exec = docker.execCreateCmd(DockerWorkspaces.containerName(id)).withCmd("sh", "-c", command).withAttachStdout(true).withAttachStderr(true).exec().getId();
		StringBuilder out = new StringBuilder();
		docker.execStartCmd(exec).exec(new ResultCallback.Adapter<Frame>() {
			@Override
			public void onNext(Frame frame) {
				out.append(new String(frame.getPayload(), StandardCharsets.UTF_8));
			}
		}).awaitCompletion(30, TimeUnit.SECONDS);
		return out.toString().strip();
	}

	private void waitForLoss() throws InterruptedException {
		for (int i = 0; i < 100 && lost.isEmpty(); i++) {
			Thread.sleep(100);
		}
	}

	@Test
	void aLostWorkspaceIsReportedAndComesBackWithItsFiles() throws Exception {
		workspaces.start(id, image, "demo-university", null);
		sh("mkdir -p /home/coder/workspace/pkg && echo 'print(\"my work\")' > /home/coder/workspace/pkg/mine.py && echo done > /home/coder/workspace/notes.txt");
		Path autosave = workspaces.archive(id, 100L << 20);

		// The container is killed: the machine ran out of memory, say.
		docker.killContainerCmd(DockerWorkspaces.containerName(id)).exec();
		waitForLoss();
		assertThat(lost).as("reported").hasSize(1);
		assertThat(lost.get(0).workspaceId()).isEqualTo(id);
		assertThat(lost.get(0).institutionId()).isEqualTo("demo-university");
		assertThat(lost.get(0).reason()).contains("stopped");

		// What the API then asks for: the same workspace, from the autosave.
		workspaces.start(id, image, "demo-university", autosave);
		Files.deleteIfExists(autosave);
		assertThat(sh("cat /home/coder/workspace/pkg/mine.py")).isEqualTo("print(\"my work\")");
		assertThat(sh("cat /home/coder/workspace/notes.txt")).isEqualTo("done");
		assertThat(sh("stat -c '%u:%g' /home/coder/workspace/pkg/mine.py /home/coder/workspace/pkg")).isEqualTo("1000:1000\n1000:1000");
		assertThat(sh("echo more >> /home/coder/workspace/pkg/mine.py && echo writable")).as("the candidate can keep editing").isEqualTo("writable");
		assertThat(sh("ls /home/coder/workspace")).as("their files, not the starter project over them").contains("pkg").contains("notes.txt");
		assertThat(lost).as("restoring is not a new loss").hasSize(1);
	}

	@Test
	void aWorkspaceRemovedByTheRunnerIsNotALoss() throws Exception {
		workspaces.start(id, image, "demo-university", null);
		workspaces.remove(id);
		Thread.sleep(3000);
		assertThat(lost).isEmpty();
	}

	@Test
	void aRemovedContainerIsALossToo() throws Exception {
		workspaces.start(id, image, "demo-university", null);
		docker.removeContainerCmd(DockerWorkspaces.containerName(id)).withForce(true).exec();
		waitForLoss();
		assertThat(lost).hasSize(1);
		assertThat(lost.get(0).workspaceId()).isEqualTo(id);
	}

	@Test
	void whatALostWorkspaceLeftBehindIsRemovedAfterAWhile() throws Exception {
		workspaces.start(id, image, "demo-university", null);
		docker.removeContainerCmd(DockerWorkspaces.containerName(id)).withForce(true).exec();
		waitForLoss();
		// Its network and project volume are still there; they are not removed at once (it may be about to be restored) ...
		assertThat(workspaces.sweepLeftovers(java.time.Duration.ofMinutes(5))).isZero();
		assertThat(docker.listNetworksCmd().withNameFilter(DockerWorkspaces.networkName(id)).exec()).isNotEmpty();
		// ... but once it has been gone for the grace period, they are (so are those of any other workspace of this machine that lost its container).
		assertThat(workspaces.sweepLeftovers(java.time.Duration.ZERO)).isGreaterThanOrEqualTo(1);
		assertThat(docker.listNetworksCmd().withNameFilter(DockerWorkspaces.networkName(id)).exec()).isEmpty();
		assertThat(docker.listVolumesCmd().withFilter("name", java.util.List.of(DockerWorkspaces.volumeName(id))).exec().getVolumes()).isNullOrEmpty();
	}

}
