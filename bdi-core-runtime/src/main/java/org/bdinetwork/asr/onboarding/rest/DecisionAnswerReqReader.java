package org.bdinetwork.asr.onboarding.rest;

import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.Provider;

import org.bdinetwork.asr.onboarding.dto.DecisionAnswerReq;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/// Reads the optional [DecisionAnswerReq] body of the per-decision answer verbs under any content type, so an answer
/// posted with no body and no `Content-Type` still reaches the verb. An empty body reads as a request without a reason.
///
/// @apiNote An `application/json` body goes through the same [ObjectMapper] the JSON reader uses; a body that does not
///          parse is a 400.
@Provider
@Consumes(MediaType.WILDCARD)
class DecisionAnswerReqReader implements MessageBodyReader<DecisionAnswerReq> {

    private static final DecisionAnswerReq NO_REASON = new DecisionAnswerReq(null);

    private final ObjectMapper objectMapper;

    DecisionAnswerReqReader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean isReadable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
        return type == DecisionAnswerReq.class;
    }

    @Override
    public DecisionAnswerReq readFrom(
            Class<DecisionAnswerReq> type,
            Type genericType,
            Annotation[] annotations,
            MediaType mediaType,
            MultivaluedMap<String, String> httpHeaders,
            InputStream entityStream) throws IOException {
        var body = entityStream.readAllBytes();
        if (new String(body, StandardCharsets.UTF_8).isBlank()) {
            return NO_REASON;
        }
        try {
            return objectMapper.readValue(body, DecisionAnswerReq.class);
        } catch (JsonProcessingException malformed) {
            throw new BadRequestException("The decision answer body is not a valid JSON object", malformed);
        }
    }
}
