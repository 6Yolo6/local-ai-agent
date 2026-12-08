package com.localai.agent.assistant;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.localai.agent.ollama.ModelApiClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GyingBridgePollingTest {
    @TempDir Path directory;
    private final ObjectMapper mapper = new ObjectMapper();

    private HttpServer server() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable);
            thread.setDaemon(true);
            return thread;
        }));
        return server;
    }

    @Test
    void reusesConnectionsAndReloadsARotatedToken() throws Exception {
        HttpServer server = server();
        List<Integer> ports = new CopyOnWriteArrayList<>();
        List<String> tokens = new CopyOnWriteArrayList<>();
        server.createContext("/", exchange -> {
            ports.add(exchange.getRemoteAddress().getPort());
            tokens.add(exchange.getRequestHeaders().getFirst("X-AI-Bridge-Token"));
            exchange.getRequestBody().readAllBytes();
            byte[] body = mapper.writeValueAsBytes(mapper.createObjectNode());
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        Path token = directory.resolve("token");
        Files.writeString(token, "fixture-first-token");
        GyingBridge bridge = new GyingBridge(mock(AssistantService.class), mapper,
                "http://127.0.0.1:" + server.getAddress().getPort(), token.toString());
        try {
            bridge.pollOnce();
            Files.writeString(token, "fixture-rotated-token-longer");
            bridge.pollOnce();
            assertThat(tokens).containsExactly("fixture-first-token", "fixture-rotated-token-longer");
            assertThat(ports).hasSize(2);
            assertThat(ports.get(0)).isEqualTo(ports.get(1));
        } finally {
            bridge.close();
            server.stop(0);
        }
    }

    @Test
    void longPollCarriesSettingsAndDrainsWithoutExtraIdleRequestsOrReplayingInference() throws Exception {
        HttpServer server = server();
        AtomicInteger polls = new AtomicInteger(), legacyCalls = new AtomicInteger();
        CountDownLatch firstPoll = new CountDownLatch(1), nextPoll = new CountDownLatch(1), delivered = new CountDownLatch(1);
        Semaphore responses = new Semaphore(0);
        String id = UUID.randomUUID().toString(), lease = UUID.randomUUID().toString();
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            ObjectNode request = (ObjectNode) mapper.readTree(exchange.getRequestBody());
            ObjectNode body = mapper.createObjectNode();
            if (path.endsWith("/poll")) {
                int count = polls.incrementAndGet();
                assertThat(request.path("appliedVersion").asLong()).isEqualTo(18);
                if (count == 1) firstPoll.countDown(); else nextPoll.countDown();
                try {
                    if (!responses.tryAcquire(8, TimeUnit.SECONDS)) return;
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    return;
                }
                body.put("pollProtocol", 1).putObject("settings").put("version", 18);
                if (count == 1) {
                    body.put("jobId", id).put("lease", lease);
                    body.putObject("request").put("message", "fixture question").putArray("history");
                }
            } else if (path.endsWith("/" + id)) {
                delivered.countDown();
            } else {
                legacyCalls.incrementAndGet();
            }
            byte[] bytes = mapper.writeValueAsBytes(body);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        Path token = directory.resolve("token");
        Files.writeString(token, "fixture-bridge-token");
        AssistantService assistant = mock(AssistantService.class);
        when(assistant.runForJob(any(), eq(id), eq(lease))).thenReturn(mapper.createObjectNode().put("scope", "gying").put("answer", "fixture answer"));
        ModelApiClient settings = mock(ModelApiClient.class);
        when(settings.runtimeVersion()).thenReturn(18L);
        GyingBridge bridge = new GyingBridge(assistant, mapper,
                "http://127.0.0.1:" + server.getAddress().getPort(), token.toString());
        ReflectionTestUtils.setField(bridge, "modelSettings", settings);
        try {
            bridge.start();
            assertThat(firstPoll.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(polls).hasValue(1);
            responses.release();
            assertThat(delivered.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(nextPoll.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(legacyCalls).hasValue(0);
            verify(settings, never()).applySettings(any());
            verify(assistant, times(1)).runForJob(any(), eq(id), eq(lease));
            long started = System.nanoTime();
            bridge.close();
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(2000);
        } finally {
            responses.release(2);
            bridge.close();
            server.stop(0);
        }
    }

    @Test
    void unsupportedLongPollingFallsBackToTheLegacyClaimEndpoint() throws Exception {
        HttpServer server = server();
        AtomicInteger polls = new AtomicInteger(), claims = new AtomicInteger();
        CountDownLatch legacyClaim = new CountDownLatch(1);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            exchange.getRequestBody().readAllBytes();
            if (path.endsWith("/poll")) {
                polls.incrementAndGet();
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            if (path.endsWith("/claim")) {
                claims.incrementAndGet();
                legacyClaim.countDown();
            }
            byte[] body = mapper.createObjectNode().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        Path token = directory.resolve("token");
        Files.writeString(token, "fixture-bridge-token");
        GyingBridge bridge = new GyingBridge(mock(AssistantService.class), mapper,
                "http://127.0.0.1:" + server.getAddress().getPort(), token.toString());
        try {
            bridge.start();
            assertThat(legacyClaim.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(polls).hasValue(1);
            assertThat(claims).hasValue(1);
        } finally {
            bridge.close();
            server.stop(0);
        }
    }
}
