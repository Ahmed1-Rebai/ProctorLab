package com.proctorlab.platform;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	static final String STORAGE_ACCESS_KEY = "proctorlab";

	static final String STORAGE_SECRET_KEY = "proctorlab-secret";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:17"));
	}

	@Bean
	@ServiceConnection
	RabbitMQContainer rabbitContainer() {
		return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.2-management"));
	}

	/** S3-compatible object storage, as in docker-compose.yml. */
	@Bean
	GenericContainer<?> objectStorageContainer() {
		return new GenericContainer<>(DockerImageName.parse("rustfs/rustfs:1.0.0"))
			.withEnv("RUSTFS_ACCESS_KEY", STORAGE_ACCESS_KEY)
			.withEnv("RUSTFS_SECRET_KEY", STORAGE_SECRET_KEY)
			.withExposedPorts(9000)
			.waitingFor(Wait.forHttp("/health").forPort(9000));
	}

	@Bean
	DynamicPropertyRegistrar objectStorageProperties(GenericContainer<?> objectStorageContainer) {
		return registry -> {
			registry.add("proctorlab.storage.endpoint",
					() -> "http://" + objectStorageContainer.getHost() + ":" + objectStorageContainer.getMappedPort(9000));
			registry.add("proctorlab.storage.public-endpoint",
					() -> "http://" + objectStorageContainer.getHost() + ":" + objectStorageContainer.getMappedPort(9000));
			registry.add("proctorlab.storage.access-key", () -> STORAGE_ACCESS_KEY);
			registry.add("proctorlab.storage.secret-key", () -> STORAGE_SECRET_KEY);
		};
	}

}
