package org.viapivov.exposer.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.ref.Reference;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.viapivov.exposer.container.WeakCollection;
import org.viapivov.exposer.parser.GsonRpcProcessor;

public class ExposerServerTest {

    @Test
    void handlesSyncAsyncSwitchErrorsAndShutdown() throws Exception {
        Collection<EchoTarget> instances = new WeakCollection<>();
        EchoTarget target = new EchoTarget();
        instances.add(target);

        ServerSocket serverSocket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        GsonRpcProcessor<EchoTarget> parser = GsonRpcProcessor.compile(EchoTarget.class);
        ExposerServer<EchoTarget> server = new ExposerServer<>(serverSocket, () -> instances, parser, false, 2);
        ExposerServerRunner<EchoTarget> runner = new ExposerServerRunner<>(server, new ServerThreadFactory("test-rpc"));
        Thread serverThread = runner.start();

        int port = server.getPort();
        try {
            // 1. Sync call + malformed JSON recovery
            try (Socket client = new Socket("127.0.0.1", port);
                    BufferedWriter out = new BufferedWriter(
                            new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8));
                    BufferedReader in = new BufferedReader(
                            new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"echo\",\"id\":1,\"params\":\"hello\"}\n");
                out.flush();
                assertEquals("{\"jsonrpc\":\"2.0\",\"result\":\"echo:hello\",\"id\":1}", in.readLine());

                out.write("{broken json\n");
                out.flush();
                String errorLine = in.readLine();
                assertTrue(errorLine.contains("\"code\":-32700"));

                // Server still alive after parse error
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"echo\",\"id\":2,\"params\":\"ok\"}\n");
                out.flush();
                assertEquals("{\"jsonrpc\":\"2.0\",\"result\":\"echo:ok\",\"id\":2}", in.readLine());

                // 2. Switch to async mode and verify responses are delivered
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"rpcSwitchAsync\",\"id\":3}\n");
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"echo\",\"id\":4,\"params\":\"a1\"}\n");
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"echo\",\"id\":5,\"params\":\"a2\"}\n");
                out.flush();
                client.shutdownOutput();

                Set<String> asyncResponses = new HashSet<>();
                String line;
                while ((line = in.readLine()) != null) {
                    asyncResponses.add(line);
                }
                assertTrue(server.isAsync());
                assertEquals(Set.of(
                        "{\"jsonrpc\":\"2.0\",\"result\":\"echo:a1\",\"id\":4}",
                        "{\"jsonrpc\":\"2.0\",\"result\":\"echo:a2\",\"id\":5}"), asyncResponses);
            }

            // 3. Switch back to sync, then shut down
            try (Socket client = new Socket("127.0.0.1", port);
                    BufferedWriter out = new BufferedWriter(
                            new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8));
                    BufferedReader in = new BufferedReader(
                            new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"rpcSwitchSync\",\"id\":6}\n");
                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"echo\",\"id\":7,\"params\":\"sync\"}\n");
                out.flush();
                assertEquals("{\"jsonrpc\":\"2.0\",\"result\":\"echo:sync\",\"id\":7}", in.readLine());
                assertFalse(server.isAsync());

                out.write("{\"jsonrpc\":\"2.0\",\"method\":\"rpcShutdown\",\"id\":8}\n");
                out.flush();
                client.shutdownOutput();
                in.readLine();
            }

            serverThread.join(5000);
            assertFalse(serverThread.isAlive());
            assertFalse(server.isRunning());
            assertTrue(serverSocket.isClosed());
        } finally {
            server.shutdown();
            serverThread.join(2000);
            Reference.reachabilityFence(target);
        }
    }

    public static class EchoTarget {
        public String echo(String msg) {
            return "echo:" + msg;
        }
    }

    @Test
    void returnsErrorWhenNoLiveInstancesExist() throws Exception {
        Collection<EchoTarget> instances = new WeakCollection<>();
        ServerSocket serverSocket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        GsonRpcProcessor<EchoTarget> parser = GsonRpcProcessor.compile(EchoTarget.class);
        ExposerServer<EchoTarget> server = new ExposerServer<>(serverSocket, () -> instances, parser, false, 2);
        ExposerServerRunner<EchoTarget> runner = new ExposerServerRunner<>(server, new ServerThreadFactory("empty-rpc"));
        Thread serverThread = runner.start();

        try (Socket client = new Socket("127.0.0.1", server.getPort());
                BufferedWriter out = new BufferedWriter(
                        new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8));
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
            out.write("{\"jsonrpc\":\"2.0\",\"method\":\"echo\",\"id\":1,\"params\":\"hi\"}\n");
            out.flush();
            String resp = in.readLine();
            assertTrue(resp.contains("\"code\":-32000"));
        } finally {
            server.shutdown();
            serverThread.join(2000);
        }
    }
}
