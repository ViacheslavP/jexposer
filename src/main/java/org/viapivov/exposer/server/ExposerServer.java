package org.viapivov.exposer.server;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.viapivov.exposer.Args;
import org.viapivov.exposer.parser.CustomParsingException;
import org.viapivov.exposer.parser.GsonRpcProcessor;

/**
 * JSON-RPC 2.0 server using Java 25 virtual threads for asynchronous invocations.
 *
 * @param <T> target class type
 */
public class ExposerServer<T> implements AutoCloseable {

    public static final String CMD_SHUTDOWN = "rpcShutdown";
    public static final String CMD_SWITCH_SYNC = "rpcSwitchSync";
    public static final String CMD_SWITCH_ASYNC = "rpcSwitchAsync";

    private static final Logger LOGGER = LoggerFactory.getLogger(ExposerServer.class);

    private final ServerSocket serverSocket;
    private final Supplier<Collection<T>> instancesSupplier;
    private final GsonRpcProcessor<T> parser;
    private final ExecutorService asyncExecutor;
    private volatile boolean async;
    private volatile boolean running;

    public ExposerServer(ServerSocket serverSocket, Collection<T> instances, GsonRpcProcessor<T> parser,
            boolean initialAsync) {
        this(serverSocket, () -> instances, parser, initialAsync, Args.PARALLELISM);
    }

    public ExposerServer(ServerSocket serverSocket, Supplier<Collection<T>> instancesSupplier,
            GsonRpcProcessor<T> parser, boolean initialAsync, int parallelism) {
        this.serverSocket = serverSocket;
        this.instancesSupplier = instancesSupplier;
        this.parser = parser;
        this.async = initialAsync;
        this.running = true;
        this.asyncExecutor = Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("jexposer-vt-", 1).factory());
    }

    public void listen() {
        LOGGER.info("JExposer (Java 25 native) listening on {}:{} (mode={})",
                serverSocket.getInetAddress().getHostAddress(),
                serverSocket.getLocalPort(),
                async ? "async-virtual-threads" : "sync");
        while (running && !serverSocket.isClosed()) {
            try {
                Socket client = serverSocket.accept();
                handleClient(client);
            } catch (SocketException se) {
                if (!running || serverSocket.isClosed()) {
                    LOGGER.debug("Server socket closed; exiting listen loop");
                    break;
                }
                LOGGER.warn("Socket error while accepting connection", se);
            } catch (IOException ioe) {
                LOGGER.warn("I/O error while accepting connection", ioe);
            }
        }
        asyncExecutor.shutdown();
    }

    private void handleClient(Socket client) {
        Object writeLock = new Object();
        List<CompletableFuture<Void>> pending = new ArrayList<>();
        try (Socket socket = client;
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter writer = new BufferedWriter(
                        new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            String message;
            while (running && (message = reader.readLine()) != null) {
                if (message.isBlank()) {
                    continue;
                }
                LOGGER.debug("Received request: {}", message);
                ControlSignal signal = processMessage(message, writer, writeLock, pending);
                if (signal == ControlSignal.SHUTDOWN) {
                    break;
                }
            }
            awaitPending(pending);
        } catch (IOException ioe) {
            if (running) {
                LOGGER.warn("Client connection error", ioe);
            }
        }
    }

    private ControlSignal processMessage(String message, BufferedWriter writer, Object writeLock,
            List<CompletableFuture<Void>> pending) throws IOException {
        ControlSignal[] controlHolder = new ControlSignal[] { ControlSignal.NONE };
        JsonRequest request;
        try {
            request = parser.fromJson(message, methodName -> {
                ControlSignal detected = switch (methodName) {
                    case CMD_SHUTDOWN -> ControlSignal.SHUTDOWN;
                    case CMD_SWITCH_SYNC -> ControlSignal.SWITCH_SYNC;
                    case CMD_SWITCH_ASYNC -> ControlSignal.SWITCH_ASYNC;
                    default -> ControlSignal.NONE;
                };
                if (detected != ControlSignal.NONE) {
                    controlHolder[0] = detected;
                    throw new ControlAbort();
                }
            });
        } catch (ControlAbort abort) {
            return handleControl(controlHolder[0]);
        } catch (CustomParsingException cpe) {
            sendResponse(cpe.getResponse(), writer, writeLock);
            return ControlSignal.NONE;
        }

        respond(request, writer, writeLock, pending);
        return ControlSignal.NONE;
    }

    private ControlSignal handleControl(ControlSignal signal) {
        return switch (signal) {
            case SHUTDOWN -> {
                LOGGER.info("Received {}; shutting down JExposer server", CMD_SHUTDOWN);
                shutdown();
                yield ControlSignal.SHUTDOWN;
            }
            case SWITCH_SYNC -> {
                LOGGER.info("Switched JExposer server to synchronous mode");
                this.async = false;
                yield ControlSignal.SWITCH_SYNC;
            }
            case SWITCH_ASYNC -> {
                LOGGER.info("Switched JExposer server to asynchronous virtual-thread mode");
                this.async = true;
                yield ControlSignal.SWITCH_ASYNC;
            }
            case NONE -> ControlSignal.NONE;
        };
    }

    private void respond(JsonRequest request, BufferedWriter writer, Object writeLock,
            List<CompletableFuture<Void>> pending) throws IOException {
        Collection<T> instances = instancesSupplier.get();
        if (instances == null || instances.isEmpty()) {
            JsonResponse error = new JsonResponse(
                    request.getJsonrpc(),
                    JsonError.noInstances("No live instances of target class available"),
                    request.getId());
            sendResponse(error, writer, writeLock);
            return;
        }
        if (async) {
            for (T instance : instances) {
                CompletableFuture<Void> task = CompletableFuture.runAsync(() -> {
                    JsonResponse response = request.invoke(instance);
                    try {
                        sendResponse(response, writer, writeLock);
                    } catch (IOException ioe) {
                        LOGGER.warn("Failed to write async response", ioe);
                    }
                }, asyncExecutor);
                pending.add(task);
            }
        } else {
            for (T instance : instances) {
                JsonResponse response = request.invoke(instance);
                sendResponse(response, writer, writeLock);
            }
        }
    }

    private void sendResponse(JsonResponse response, BufferedWriter writer, Object writeLock) throws IOException {
        String payload;
        try {
            payload = parser.toJson(response);
        } catch (RuntimeException ex) {
            LOGGER.warn("Failed to serialize JSON-RPC response", ex);
            JsonResponse fallback = new JsonResponse(
                    response.getJsonrpc(),
                    JsonError.exception("Failed to serialize result", ex),
                    response.getId());
            payload = parser.toJson(fallback);
        }
        LOGGER.debug("Sending response: {}", payload);
        synchronized (writeLock) {
            writer.write(payload);
            writer.newLine();
            writer.flush();
        }
    }

    private void awaitPending(List<CompletableFuture<Void>> pending) {
        if (!pending.isEmpty()) {
            CompletableFuture.allOf(pending.toArray(new CompletableFuture[0])).join();
        }
    }

    public boolean isAsync() {
        return async;
    }

    public boolean isRunning() {
        return running;
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    public void shutdown() {
        running = false;
        try {
            if (!serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ioe) {
            LOGGER.warn("Error closing server socket", ioe);
        }
        asyncExecutor.shutdown();
    }

    @Override
    public void close() {
        shutdown();
    }

    private enum ControlSignal {
        NONE,
        SHUTDOWN,
        SWITCH_SYNC,
        SWITCH_ASYNC
    }

    private static final class ControlAbort extends RuntimeException {
        private ControlAbort() {
            super(null, null, false, false);
        }
    }
}
