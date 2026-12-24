package org.gabbromc.gabbro.harness.bench;

/** Child process for portable timeout tests. It is not a server. */
public final class ProcessProbe {
    private ProcessProbe() {
    }

    public static void main(String[] args) throws InterruptedException {
        if (args.length > 0 && "hang".equals(args[0])) {
            Thread.sleep(120_000L);
            return;
        }
        System.out.println("probe-ok");
    }
}
