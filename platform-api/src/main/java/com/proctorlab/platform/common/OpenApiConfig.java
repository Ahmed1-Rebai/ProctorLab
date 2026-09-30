package com.proctorlab.platform.common;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.models.media.Schema;

import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.filter.TypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Marks record fields annotated with JSpecify {@code @Nullable} as nullable in the OpenAPI
 * description, so the generated TypeScript client types them as {@code T | null}.
 */
@Configuration
class OpenApiConfig {

	private static final String BASE_PACKAGE = "com.proctorlab.platform";

	@Bean
	@SuppressWarnings("rawtypes") // swagger-models exposes raw Schema maps
	OpenApiCustomizer nullableRecordFields() {
		Map<String, Class<?>> records = apiRecords();
		return openApi -> {
			if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
				return;
			}
			Map<String, Schema> schemas = openApi.getComponents().getSchemas();
			for (Map.Entry<String, Schema> entry : schemas.entrySet()) {
				Class<?> type = records.get(entry.getKey());
				Map<String, Schema> properties = entry.getValue().getProperties();
				if (type == null || properties == null) {
					continue;
				}
				for (RecordComponent component : type.getRecordComponents()) {
					Schema<?> property = properties.get(component.getName());
					if (property != null && component.getAnnotatedType().isAnnotationPresent(Nullable.class)) {
						makeNullable(property);
					}
				}
			}
		};
	}

	private static void makeNullable(Schema<?> property) {
		if (property.get$ref() != null) {
			return;
		}
		property.addType("null");
		if (property.getEnum() != null && !property.getEnum().contains(null)) {
			List<Object> values = new ArrayList<>(property.getEnum());
			values.add(null);
			@SuppressWarnings("unchecked")
			Schema<Object> untyped = (Schema<Object>) property;
			untyped.setEnum(values);
		}
	}

	/** Every record under the application package, by simple name (the name springdoc gives its schema). */
	private static Map<String, Class<?>> apiRecords() {
		TypeFilter isRecord = (reader, factory) -> "java.lang.Record".equals(reader.getClassMetadata().getSuperClassName());
		var scanner = new ClassPathScanningCandidateComponentProvider(false) {
			@Override
			protected boolean isCandidateComponent(org.springframework.beans.factory.annotation.AnnotatedBeanDefinition definition) {
				return definition.getMetadata().isIndependent();
			}
		};
		scanner.addIncludeFilter(isRecord);
		Map<String, Class<?>> records = new HashMap<>();
		for (var definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
			Class<?> type = ClassUtils.resolveClassName(definition.getBeanClassName(), OpenApiConfig.class.getClassLoader());
			records.put(type.getSimpleName(), type);
		}
		return records;
	}

}
