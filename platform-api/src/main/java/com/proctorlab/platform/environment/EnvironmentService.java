package com.proctorlab.platform.environment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import com.proctorlab.contracts.BuildEnvironment;
import com.proctorlab.contracts.Template;
import com.proctorlab.platform.common.NotFoundException;
import com.proctorlab.platform.common.ProblemException;
import com.proctorlab.platform.environment.EnvironmentApi.BuildDetails;
import com.proctorlab.platform.environment.EnvironmentApi.BuildStatus;
import com.proctorlab.platform.environment.EnvironmentApi.BuildView;
import com.proctorlab.platform.environment.EnvironmentApi.EnvironmentDetails;
import com.proctorlab.platform.environment.EnvironmentApi.EnvironmentRequest;
import com.proctorlab.platform.environment.EnvironmentApi.EnvironmentSummary;
import com.proctorlab.platform.environment.EnvironmentApi.TemplateView;
import com.proctorlab.platform.identity.CurrentUser;

/** Teachers' environments and their builds. Building sends BuildEnvironment to the Runner Node. */
@Service
@Transactional
public class EnvironmentService {

	private static final Map<Template, String[]> LABELS = Map.of(
			Template.JAVA_MAVEN, new String[] { "Java with Maven", "Java 25, Maven 3.9 and JUnit 6. Your pom.xml's dependencies are downloaded when the image is built." },
			Template.PYTHON, new String[] { "Python", "Python 3 with pytest. The packages of your requirements.txt are installed when the image is built." },
			Template.NODE, new String[] { "Node.js", "Node.js 24 and npm. The packages of your package.json are installed when the image is built." },
			Template.CPP, new String[] { "C and C++", "GCC, CMake and clangd." });

	private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
	};

	private final EnvironmentRepository environments;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	EnvironmentService(EnvironmentRepository environments, JdbcClient jdbc, JsonMapper json, ApplicationEventPublisher events, Clock clock) {
		this.environments = environments;
		this.jdbc = jdbc;
		this.json = json;
		this.events = events;
		this.clock = clock;
	}

	/** The templates, with the starting content of their editable files. */
	@Transactional(readOnly = true)
	public List<TemplateView> templates() {
		return Arrays.stream(Template.values()).map(template -> new TemplateView(template, LABELS.get(template)[0], LABELS.get(template)[1],
				template.editableFiles().stream().sorted().collect(Collectors.toMap(Function.identity(), name -> starter(template, name),
						(a, b) -> a, LinkedHashMap::new)),
				TemplateFiles.exampleHiddenTests(template), TemplateFiles.exampleSolution(template))).toList();
	}

	@Transactional(readOnly = true)
	public List<EnvironmentSummary> list() {
		List<Environment> all = environments.findAllByOrderByNameAsc();
		Map<UUID, BuildView> latest = all.isEmpty() ? Map.of() : jdbc.sql(BUILDS + """
				where b.environment_id in (:ids) and b.number = (select max(number) from environment_builds where environment_id = b.environment_id)
				""").param("ids", all.stream().map(Environment::getId).toList())
			.query((rs, n) -> Map.entry(rs.getObject("environment_id", UUID.class), build(rs))).list().stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		return all.stream().map(e -> new EnvironmentSummary(e.getId(), e.getName(), e.getTemplate(), e.getUpdatedAt(), latest.get(e.getId()))).toList();
	}

	public EnvironmentDetails create(EnvironmentRequest request) {
		requireEditable(request);
		Environment environment = environments.save(new Environment(request.name().strip(), request.template(), request.files(), CurrentUser.id(), clock.instant()));
		return details(environment);
	}

	@Transactional(readOnly = true)
	public EnvironmentDetails get(UUID id) {
		return details(find(id));
	}

	public EnvironmentDetails update(UUID id, EnvironmentRequest request) {
		requireEditable(request);
		Environment environment = find(id);
		environment.update(request.name().strip(), request.template(), request.files(), clock.instant());
		return details(environment);
	}

	public void delete(UUID id) {
		Environment environment = find(id);
		// An exam's coding task, or a workspace, still needs it.
		Integer inUse = jdbc.sql("""
				select (select count(*) from exam_items where content ->> 'environmentId' = :id)
				     + (select count(*) from workspaces where environment_id = :uuid)
				""")
			.param("id", id.toString()).param("uuid", id).query(Integer.class).single();
		if (inUse > 0) {
			throw ProblemException.conflict("Environment in use", "A coding task or a workspace uses this environment: remove the task from its exam first.");
		}
		environments.delete(environment);
	}

	/**
	 * Queues a build (one at a time per environment). The command is stored with this transaction and
	 * sent to RabbitMQ after it commits.
	 */
	public BuildView build(UUID id) {
		Environment environment = find(id);
		// Serialises concurrent requests for the same environment.
		jdbc.sql("select id from environments where id = :id for update").param("id", id).query(UUID.class).single();
		Integer running = jdbc.sql("select count(*) from environment_builds where environment_id = :id and status in ('QUEUED', 'RUNNING')")
			.param("id", id).query(Integer.class).single();
		if (running > 0) {
			throw ProblemException.conflict("Build in progress", "Wait for the current build of this environment to finish.");
		}
		int number = jdbc.sql("select coalesce(max(number), 0) + 1 from environment_builds where environment_id = :id")
			.param("id", id).query(Integer.class).single();
		UUID buildId = UUID.randomUUID();
		Instant now = clock.instant();
		jdbc.sql("""
				insert into environment_builds (id, institution_id, environment_id, number, status, requested_by, requested_at)
				values (:id, :institution, :environment, :number, 'QUEUED', :by, :now)
				""")
			.param("id", buildId).param("institution", environment.getInstitutionId()).param("environment", id)
			.param("number", number).param("by", CurrentUser.id()).param("now", Timestamp.from(now))
			.update();
		events.publishEvent(new BuildEnvironment(buildId, id, environment.getInstitutionId(), environment.getTemplate(),
				environment.getFiles(), "proctorlab/env-" + id + ":" + number));
		return new BuildView(buildId, number, BuildStatus.QUEUED, now, null, null, null, List.of(), null);
	}

	@Transactional(readOnly = true)
	public BuildDetails buildDetails(UUID environmentId, UUID buildId) {
		Environment environment = find(environmentId);
		return jdbc.sql(BUILDS + " where b.id = :id and b.environment_id = :environment")
			.param("id", buildId).param("environment", environment.getId())
			.query((rs, n) -> new BuildDetails(build(rs), rs.getString("log"))).optional()
			.orElseThrow(() -> new NotFoundException("Build not found", "No build " + buildId + " for this environment."));
	}

	private EnvironmentDetails details(Environment environment) {
		List<BuildView> builds = jdbc.sql(BUILDS + " where b.environment_id = :id order by b.number desc limit 10")
			.param("id", environment.getId()).query((rs, n) -> build(rs)).list();
		return new EnvironmentDetails(environment.getId(), environment.getName(), environment.getTemplate(), environment.getFiles(),
				environment.getUpdatedAt(), builds);
	}

	private Environment find(UUID id) {
		return environments.findById(id).orElseThrow(() -> new NotFoundException("Environment not found", "No environment with id " + id + "."));
	}

	private static void requireEditable(EnvironmentRequest request) {
		List<String> refused = request.files().keySet().stream().filter(name -> !request.template().editableFiles().contains(name)).sorted().toList();
		if (!refused.isEmpty()) {
			throw ProblemException.badRequest("Invalid files", "The " + LABELS.get(request.template())[0] + " template does not accept "
					+ String.join(", ", refused) + (request.template().editableFiles().isEmpty() ? "." : "; it accepts " + request.template().editableFiles() + "."));
		}
	}

	private static String starter(Template template, String name) {
		try {
			return new ClassPathResource("environments/" + template.directory() + "/workspace/" + name).getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static final String BUILDS = """
			select b.id, b.environment_id, b.number, b.status, b.requested_at, b.finished_at, b.image, b.digest, b.checks::text as checks,
			       b.error, b.log
			from environment_builds b
			""";

	private BuildView build(ResultSet rs) throws SQLException {
		Timestamp finished = rs.getTimestamp("finished_at");
		return new BuildView(rs.getObject("id", UUID.class), rs.getInt("number"), BuildStatus.valueOf(rs.getString("status")),
				rs.getTimestamp("requested_at").toInstant(), finished == null ? null : finished.toInstant(), rs.getString("image"),
				rs.getString("digest"), json.readValue(rs.getString("checks"), STRINGS), rs.getString("error"));
	}

}
