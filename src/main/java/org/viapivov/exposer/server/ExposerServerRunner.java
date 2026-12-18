package org.viapivov.exposer.server;

import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.concurrent.ThreadFactory;

import org.viapivov.exposer.Args;
import org.viapivov.exposer.advice.InstanceSalvager;
import org.viapivov.exposer.parser.GsonRpcProcessor;

public class ExposerServerRunner<T> {

    private static final int BACKLOG = 50;

    private final ExposerServer<T> server;
    private final ThreadFactory threadFactory;

    public ExposerServerRunner(ExposerServer<T> server, ThreadFactory threadFactory) {
        this.server = server;
        this.threadFactory = threadFactory;
    }

    public Thread start() {
        Thread thread = threadFactory.newThread(server::listen);
        thread.start();
        return thread;
    }

    public void stop() {
        server.shutdown();
    }

    public ExposerServer<T> getServer() {
        return server;
    }

    public static <T> ExposerServerRunner<T> create(Args args, Instrumentation inst) throws IOException {
        InetAddress bindAddress = InetAddress.getByName(args.getHost());
        ServerSocket socket = new ServerSocket(args.getPort(), BACKLOG, bindAddress);

        InstanceSalvager<T> salvager = InstanceSalvager.compile(args.getClassName(), inst);
        Class<T> klass = salvager.getTargetClass();

        GsonRpcProcessor<T> parser = GsonRpcProcessor.compile(klass);
        ExposerServer<T> server = new ExposerServer<>(
                socket,
                salvager::getInstances,
                parser,
                args.isAsync(),
                Args.PARALLELISM);
        ThreadFactory threadFactory = new ServerThreadFactory(args.getThreadName());

        return new ExposerServerRunner<>(server, threadFactory);
    }
}
