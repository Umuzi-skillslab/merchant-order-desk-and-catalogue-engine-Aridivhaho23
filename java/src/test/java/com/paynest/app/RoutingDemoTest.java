package com.paynest.app;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class RoutingDemoTest {

    private static String capture(Runnable action) {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured));
        try {
            action.run();
        } finally {
            System.setOut(original);
        }
        return captured.toString();
    }

    @Test
    void theDemoShowsTheThreeRequiredScenariosAndEveryCheckPasses() {
        boolean[] allPassed = new boolean[1];
        String output = capture(() -> allPassed[0] = RoutingDemo.run());

        assertTrue(allPassed[0], "every demonstrated scenario must behave as the policy promises");
        assertFalse(output.contains("  FAIL  "), output);
        assertTrue(output.contains("--- Low amount goes to the cheaper provider ---"));
        assertTrue(output.contains("--- Unsupported bank: no provider, no fallback ---"));
        assertTrue(output.contains("--- Fallback: the cheaper provider is down ---"));
        assertTrue(output.contains("provider=NONE fallback=false"), "the unsupported-bank outcome is printed");
        assertTrue(output.contains("provider=PROVIDER_B fallback=true"), "the fallback outcome is printed");
        assertTrue(output.contains("0 failed"));
    }

    @Test
    void theDemoOutputIsReproducibleApartFromFreshTransactionsIds()
    {
        String firstRun = withoutTransactionIds(capture(RoutingDemo::run));
        String secondRun = withoutTransactionIds(capture(RoutingDemo::run));
        assertTrue(firstRun.equals(secondRun), "the demo output should be reproducible apart from fresh transaction IDs");

    }

    private static String withoutTransactionIds(String output) {
        return output.replaceAll("transactionId=[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}", 
        "transactionId=R<UUID>");
    }
}
