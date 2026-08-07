package com.zcx;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest
@ActiveProfiles("local")
class RedisSessionIT {

    @Autowired
    private SessionRepository<?> sessionRepository;

    @Test
    void createsReadsAndDeletesSpringSession() {
        SessionRepository<Session> sessionRepository = sessionRepositoryApi();
        String sessionId = null;

        try {
            Session createdSession = sessionRepository.createSession();
            sessionId = createdSession.getId();
            createdSession.setAttribute("testAttribute", "session-test-value");
            sessionRepository.save(createdSession);

            Session loadedSession = sessionRepository.findById(sessionId);
            assertNotNull(loadedSession);
            assertEquals("session-test-value", loadedSession.getAttribute("testAttribute"));

            sessionRepository.deleteById(sessionId);
            sessionId = null;
            assertNull(sessionRepository.findById(createdSession.getId()));
        } finally {
            if (sessionId != null) {
                sessionRepository.deleteById(sessionId);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private SessionRepository<Session> sessionRepositoryApi() {
        return (SessionRepository) sessionRepository;
    }
}
