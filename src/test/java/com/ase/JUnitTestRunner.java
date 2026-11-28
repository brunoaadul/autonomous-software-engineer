package com.ase;

import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

import java.io.PrintWriter;

public final class JUnitTestRunner {

    private JUnitTestRunner() {
    }

    public static void main(String[] args) {
        var request = LauncherDiscoveryRequestBuilder.request()
                .selectors(
                        DiscoverySelectors.selectClass("com.ase.infrastructure.OllamaModelProviderTest"),
                        DiscoverySelectors.selectClass("com.ase.api.ProjectControllerTest"))
                .build();
        var listener = new SummaryGeneratingListener();
        LauncherFactory.create().execute(request, listener);
        listener.getSummary().printTo(new PrintWriter(System.out, true));
        listener.getSummary().getFailures().forEach(failure -> {
            System.err.println(failure.getTestIdentifier().getDisplayName());
            failure.getException().printStackTrace();
        });
        if (listener.getSummary().getTotalFailureCount() > 0) {
            System.exit(1);
        }
    }
}
