package com.proctorlab.platform.exam;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a question asks, stored as JSON in {@code exam_items.content}. The {@code type} property
 * selects the kind; coding tasks will be added as another subtype.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes(@JsonSubTypes.Type(value = MultipleChoice.class, name = "MCQ"))
@Schema(discriminatorProperty = "type", subTypes = MultipleChoice.class,
		discriminatorMapping = @DiscriminatorMapping(value = "MCQ", schema = MultipleChoice.class))
public sealed interface ItemContent permits MultipleChoice {
}
