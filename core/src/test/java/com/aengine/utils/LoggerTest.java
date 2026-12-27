package com.aengine.utils;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A caught exception is logged with where it was thrown, not only with its message. */
class LoggerTest {

    @Test
    void anExceptionIsPrintedUnderItsMessageWithItsStackTraceAndCause() {
        Exception failure = new IllegalStateException("no disk", new IOException("cable out"));

        String out = printed(() -> Logger.error(Logger.System.ASSET, failure, "Cannot read %s", "a.atex"));

        String[] lines = out.split("\\R");
        assertTrue(lines[0].contains("ERROR") && lines[0].endsWith("Cannot read a.atex"), lines[0]);
        assertEquals("java.lang.IllegalStateException: no disk", lines[1]);
        assertTrue(lines[2].contains("at ") && lines[2].contains("LoggerTest.java"), lines[2]);
        assertTrue(out.contains("Caused by: java.io.IOException: cable out"), out);
        assertTrue(out.endsWith(java.lang.System.lineSeparator()) && !out.endsWith("\n\n"), "one line break at the end");
    }

    @Test
    void theLineNamesTheCallerWithAndWithoutAnException() {
        String with = printed(() -> Logger.warn(Logger.System.CORE, new IOException("x"), "careful"));
        String without = printed(() -> Logger.warn(Logger.System.CORE, "careful"));

        assertTrue(with.split("\\R")[0].contains("[LoggerTest.java:"), with);
        assertTrue(without.contains("[LoggerTest.java:"), without);
        assertEquals(1, without.split("\\R").length);
    }

    @Test
    void aPercentSignInTheExceptionIsPrintedAsItIs() {
        String out = printed(() -> Logger.error(Logger.System.CORE, new IOException("100%s full %d"), "Failed"));

        assertTrue(out.contains("java.io.IOException: 100%s full %d"), out);
    }

    @Test
    void aDroppedLevelPrintsNoStackTrace() {
        Logger.System.SHADER.setLevel(Logger.Level.ERROR);
        try {
            assertEquals("", printed(() -> Logger.warn(Logger.System.SHADER, new IOException("x"), "careful")));
        } finally {
            Logger.System.SHADER.setLevel(Logger.Level.DEBUG);
        }
    }

    private static String printed(Runnable logging) {
        PrintStream before = java.lang.System.out;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        java.lang.System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        try {
            logging.run();
        } finally {
            java.lang.System.setOut(before);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
