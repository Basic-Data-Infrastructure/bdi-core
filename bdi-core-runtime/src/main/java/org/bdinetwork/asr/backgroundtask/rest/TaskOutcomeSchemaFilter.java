package org.bdinetwork.asr.backgroundtask.rest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.bdinetwork.asr.backgroundtask.dto.TaskOutcomeResp;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.media.Schema;

import io.quarkus.smallrye.openapi.OpenApiFilter;

/// An OpenAPI filter that publishes [TaskOutcomeResp] as the union of every outcome record, told apart by `key`. A
/// client narrows a task's outcome by its key to the record that fills that key's message.
///
/// @implNote An outcome record names its key in the [TaskOutcomeResp#KEY_EXTENSION] extension of its class-level
///           `@Schema`. SmallRye adds every class carrying `@Schema` to the components, so a record lives in a module
///           this one does not depend on and still joins the union. The filter turns each record's extension into a
///           required single-value `key` property and a discriminator mapping entry, and drops the extension.
@OpenApiFilter(stages = OpenApiFilter.RunStage.BUILD)
public class TaskOutcomeSchemaFilter implements OASFilter {

    private static final String UNION = TaskOutcomeResp.class.getSimpleName();
    private static final String KEY = "key";
    private static final String COMPONENT_REF = "#/components/schemas/";

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        var components = openAPI.getComponents();
        if (components == null || components.getSchemas() == null) {
            return;
        }
        var schemas = components.getSchemas();
        var union = schemas.get(UNION);
        if (union == null) {
            return;
        }
        Map<String, String> mapping = new TreeMap<>();
        schemas.forEach((name, schema) -> {
            var extensions = schema.getExtensions();
            if (extensions != null && extensions.get(TaskOutcomeResp.KEY_EXTENSION) instanceof String key) {
                schema.removeExtension(TaskOutcomeResp.KEY_EXTENSION);
                withKeyProperty(schema, key);
                mapping.put(key, COMPONENT_REF + name);
            }
        });
        union.setType(null);
        union.setProperties(null);
        union.setRequired(null);
        union.setOneOf(mapping.values().stream().distinct().sorted()
                .map(ref -> OASFactory.createSchema().ref(ref)).toList());
        union.setDiscriminator(OASFactory.createDiscriminator().propertyName(KEY).mapping(mapping));
    }

    /// Puts a required `key` property, admitting only `key`, first on the record's schema.
    private static void withKeyProperty(Schema schema, String key) {
        var properties = new LinkedHashMap<String, Schema>();
        properties.put(KEY,
                OASFactory.createSchema().addType(Schema.SchemaType.STRING).enumeration(List.<Object>of(key)));
        if (schema.getProperties() != null) {
            schema.getProperties().forEach((name, property) -> {
                if (!KEY.equals(name)) {
                    properties.put(name, property);
                }
            });
        }
        schema.setProperties(properties);
        var required = new ArrayList<String>(List.of(KEY));
        if (schema.getRequired() != null) {
            schema.getRequired().stream().filter(name -> !KEY.equals(name)).forEach(required::add);
        }
        schema.setRequired(required);
    }
}
