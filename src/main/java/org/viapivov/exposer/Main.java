package org.viapivov.exposer;

import java.io.IOException;
import java.lang.instrument.Instrumentation;

import org.viapivov.exposer.server.ExposerServerRunner;

public class Main {

    public static void premain(String cli, Instrumentation inst) throws IOException {
        Args args = Args.compile(cli);
        ExposerServerRunner<?> runner = ExposerServerRunner.create(args, inst);
        runner.start();
    }
}
