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
 * Makes the OpenAPI description match how records are read and written:
 * <ul>
 * <li>fields annotated with JSpecify {@code @Nullable} are nullable, so the generated TypeScript
 * client types them as {@code T | null};</li>
 * <li>primitive fields ({@code int}, {@code boolean}, …) are required, because a request that
 * leaves one out is rejected (the API never guesses a value such as {@code virtualMachine}).</li>
 * </ul>
 */
@Configuration
class OpenApiConfig {

	private static final String BASE_PACKAGE = "com.proctorlab.platform";

	@Bean
	@SuppressWarnings("rawtypes") // swagger-models exposes raw Schema maps
	OpenApiCustomizer recordFields() {
		Map<String, Class<?>> records = apiRecords();
		return openApi -> {
			if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
				return;
			}
			Map<String, Schema> schemas = openApi.getComponents().getSchemas();
			for (Map.Entry<String, Schema> entry : schemas.entrySet()) {
				Class<?> type = records.get(entry.getKey());
				Map<String, Schema> properties = properties(entry.getValue());
				if (type == null || properties.isEmpty()) {
					continue;
				}
				for (RecordComponent component : type.getRecordComponents()) {
					Schema<?> property = properties.get(component.getName());
					if (property == null) {
						continue;
					}
					if (component.getAnnotatedType().isAnnotationPresent(Nullable.class)) {
						makeNullable(property);
					}
					// Without a "required" list every property is already required (the web client is
					// generated with --properties-required-by-default), so only extend an existing list.
					List<String> required = entry.getValue().getRequired();
					if (component.getType().isPrimitive() && required != null && !required.contains(component.getName())) {
						entry.getValue().addRequiredItem(component.getName());
					}
				}
			}
		};
	}

	/** The schema's own properties, including those of a subtype ({@code allOf: [parent, {properties}]}). */
	@SuppressWarnings("rawtypes")
	private static Map<String, Schema> properties(Schema<?> schema) {
		Map<String, Schema> properties = new HashMap<>();
		if (schema.getProperties() != null) {
			properties.putAll(schema.getProperties());
		}
		if (schema.getAllOf() != null) {
			for (Schema part : schema.getAllOf()) {
				if (part.getProperties() != null) {
					properties.putAll(part.getProperties());
				}
			}
		}
		return properties;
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
