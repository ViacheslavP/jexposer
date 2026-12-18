package org.viapivov.exposer.server;

import java.lang.ref.Reference;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

public class TestServer {

    private static final Logger LOGGER = Logger.getLogger(TestServer.class.getName());

    public static void main(String... strs) throws Exception {
        ResponsiveClass obj = new ResponsiveClass(Thread.currentThread());

        LOGGER.info("----AWAITING REQUEST----");
        LockSupport.park();
        LOGGER.info("----LETHAL DOSE TAKEN----");
        LOGGER.info("----3s TO DEATH----");
        Thread.sleep(3000);
        Reference.reachabilityFence(obj);
    }
}
