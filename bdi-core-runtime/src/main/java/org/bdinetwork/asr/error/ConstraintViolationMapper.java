package org.bdinetwork.asr.error;

import java.util.Map;
import java.util.TreeMap;
import java.util.stream.StreamSupport;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;

import static java.util.stream.Collectors.joining;

/**
 * Maps Jakarta Bean Validation constraint violations to the shared domain error model.
 */
public final class ConstraintViolationMapper {

    private ConstraintViolationMapper() {
    }

    /**
     * Maps a Bean Validation {@link ConstraintViolation} onto a {@link ViolationError}.
     */
    public static ViolationError map(ConstraintViolation<?> violation) {
        return new ViolationError(simplifyPath(violation.getPropertyPath()), violation.getMessage(),
                extractKey(violation.getMessageTemplate()), null, paramsOf(violation));
    }

    /// The numeric attributes of the violated constraint (`min`, `max`, ...), by name. Non-numeric attributes such as
    /// `message`, `groups`, `payload` and `regexp` name no value a sentence would fill in.
    private static Map<String, String> paramsOf(ConstraintViolation<?> violation) {
        var params = new TreeMap<String, String>();
        violation.getConstraintDescriptor().getAttributes().forEach((name, value) -> {
            if (value instanceof Number) {
                params.put(name, value.toString());
            }
        });
        return params;
    }

    private static String simplifyPath(Path path) {
        return StreamSupport.stream(path.spliterator(), false).filter(node -> node.getKind() == ElementKind.PROPERTY)
                .map(Path.Node::getName).collect(joining("."));
    }

    private static String extractKey(String messageTemplate) {
        if (messageTemplate.startsWith("{") && messageTemplate.endsWith("}")) {
            return messageTemplate.substring(1, messageTemplate.length() - 1);
        }
        return messageTemplate;
    }
}
