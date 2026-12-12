package com.zcx.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.controller.admission.ActivityAdmissionController;
import com.zcx.domain.vo.admission.AdmissionViews;
import java.util.*;
import java.lang.reflect.RecordComponent;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import static org.junit.jupiter.api.Assertions.*;

class Slice3OpenApiContractTest {
    @Test
    void documentedPathsAndApplicationProjectionMatchActualControllerAndRecord() throws Exception {
        JsonNode doc=new ObjectMapper().readTree(getClass().getResourceAsStream("/openapi/slice-3.yaml"));
        Set<String> actual=new HashSet<>();
        for(java.lang.reflect.Method method:ActivityAdmissionController.class.getDeclaredMethods()) {
            GetMapping get=method.getAnnotation(GetMapping.class); PostMapping post=method.getAnnotation(PostMapping.class);
            if(get!=null) { for(String path:get.value()) { actual.add("get "+path); } }
            if(post!=null) { for(String path:post.value()) { actual.add("post "+path); } }
        }
        Set<String> documented=new HashSet<>();
        doc.path("paths").fields().forEachRemaining(path -> path.getValue().fieldNames().forEachRemaining(verb -> documented.add(verb+" "+path.getKey())));
        assertEquals(actual,documented);
        Set<String> properties=new HashSet<>(); doc.path("components").path("schemas").path("Application").path("properties").fieldNames().forEachRemaining(properties::add);
        assertEquals(new HashSet<>(Arrays.stream(AdmissionViews.Application.class.getRecordComponents()).map(RecordComponent::getName).toList()),properties);
        assertFalse(properties.contains("organizerId")); assertFalse(properties.contains("candidateResultJson"));
    }
}
