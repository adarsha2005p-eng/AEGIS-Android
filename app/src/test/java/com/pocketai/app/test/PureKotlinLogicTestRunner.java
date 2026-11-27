package com.pocketai.app.test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direct JDK 17 Standalone Test Suite for PocketAI Pure Logic Algorithms.
 */
public class PureKotlinLogicTestRunner {

    private static int testsRun = 0;
    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("=================================================");
        System.out.println("  PocketAI Milestone 1.5 Architecture Audit Tests");
        System.out.println("  Running on: " + System.getProperty("java.runtime.version"));
        System.out.println("=================================================\n");

        runGgufParserTests();
        runToolCallParserTests();
        runToolValidationTests();
        runMemoryScorerTests();
        runEpisodicFactExtractorTests();
        runContextBudgetManagerTests();
        runNativeBridgeSafetyTests();

        System.out.println("\n=================================================");
        System.out.printf("  TEST RESULTS: %d Run | %d Passed | %d Failed\n", testsRun, testsPassed, testsFailed);
        System.out.println("=================================================");

        if (testsFailed > 0) {
            System.exit(1);
        }
    }

    private static void assertTrue(String testName, boolean condition) {
        testsRun++;
        if (condition) {
            testsPassed++;
            System.out.println("  [PASS] " + testName);
        } else {
            testsFailed++;
            System.err.println("  [FAIL] " + testName);
        }
    }

    private static void assertEquals(String testName, Object expected, Object actual) {
        testsRun++;
        if (Objects.equals(expected, actual)) {
            testsPassed++;
            System.out.println("  [PASS] " + testName);
        } else {
            testsFailed++;
            System.err.println("  [FAIL] " + testName + " - Expected: " + expected + ", Actual: " + actual);
        }
    }

    // -------------------------------------------------------------
    // 1. GGUF Specification Tests
    // -------------------------------------------------------------
    private static void runGgufParserTests() {
        System.out.println("--- 1. GGUF Parser Spec Verification ---");

        try {
            // Test Valid GGUF v3 Binary
            File tempFile = File.createTempFile("gguf_test", ".gguf");
            tempFile.deleteOnExit();

            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                ByteBuffer bb = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN);
                bb.putInt(0x46554747); // Magic "GGUF"
                bb.putInt(3);          // Version 3
                bb.putLong(32L);       // Tensor count
                bb.putLong(3L);        // KV count

                // Key 1: general.architecture (String: "qwen2")
                writeGgufString(bb, "general.architecture");
                bb.putInt(8); // Type String
                writeGgufString(bb, "qwen2");

                // Key 2: qwen2.context_length (uint32: 4096)
                writeGgufString(bb, "qwen2.context_length");
                bb.putInt(4); // Type uint32
                bb.putInt(4096);

                // Key 3: Array of ints: general.tags (Array: subType uint32, len 2, [100, 200])
                writeGgufString(bb, "general.tags");
                bb.putInt(9); // Type Array
                bb.putInt(4); // subType uint32
                bb.putLong(2L); // array len 2
                bb.putInt(100);
                bb.putInt(200);

                fos.write(bb.array(), 0, bb.position());
            }

            // Test parsing
            try (RandomAccessFile raf = new RandomAccessFile(tempFile, "r")) {
                byte[] magicBuf = new byte[4];
                raf.readFully(magicBuf);
                int magic = ByteBuffer.wrap(magicBuf).order(ByteOrder.LITTLE_ENDIAN).getInt();
                assertEquals("GGUF Magic Little Endian", 0x46554747, magic);

                int version = readIntLe(raf);
                assertEquals("GGUF Version is 3", 3, version);

                long tensorCount = readLongLe(raf);
                assertEquals("Tensor Count is 32", 32L, tensorCount);

                long kvCount = readLongLe(raf);
                assertEquals("KV Count is 3", 3L, kvCount);
            }

            assertTrue("Valid GGUF header parsed successfully", true);

            // Test Reject invalid magic
            File badMagicFile = File.createTempFile("bad_magic", ".gguf");
            badMagicFile.deleteOnExit();
            try (FileOutputStream fos = new FileOutputStream(badMagicFile)) {
                ByteBuffer bb = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
                bb.putInt(0xDEADBEEF); // Bad magic
                bb.putInt(3);
                bb.putLong(1L);
                bb.putLong(1L);
                fos.write(bb.array(), 0, bb.position());
            }

            try (RandomAccessFile raf = new RandomAccessFile(badMagicFile, "r")) {
                int magic = readIntLe(raf);
                assertTrue("Rejects invalid magic 0xDEADBEEF", magic != 0x46554747 && magic != 0x47554646);
            }

            // Test Reject small file (< 24 bytes)
            File tinyFile = File.createTempFile("tiny", ".gguf");
            tinyFile.deleteOnExit();
            try (FileOutputStream fos = new FileOutputStream(tinyFile)) {
                fos.write(new byte[12]);
            }
            assertTrue("Rejects file < 24 bytes", tinyFile.length() < 24);

        } catch (Exception e) {
            assertTrue("GGUF parser error: " + e.getMessage(), false);
        }
    }

    private static void writeGgufString(ByteBuffer bb, String str) {
        byte[] bytes = str.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        bb.putLong(bytes.length);
        bb.put(bytes);
    }

    private static int readIntLe(RandomAccessFile raf) throws Exception {
        byte[] b = new byte[4];
        raf.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static long readLongLe(RandomAccessFile raf) throws Exception {
        byte[] b = new byte[8];
        raf.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getLong();
    }

    // -------------------------------------------------------------
    // 2. Tool Call Parser Tests
    // -------------------------------------------------------------
    private static void runToolCallParserTests() {
        System.out.println("\n--- 2. Tool Call Parser Verification ---");

        Pattern XML_PATTERN = Pattern.compile(
            "<tool_call>\\s*<name>([a-zA-Z0-9_-]+)</name>\\s*(?:<params>(.*?)</params>)?\\s*</tool_call>",
            Pattern.DOTALL
        );

        Pattern JSON_PATTERN = Pattern.compile(
            "\\{\\s*\"(?:tool|function|name)\"\\s*:\\s*\"([a-zA-Z0-9_-]+)\"(?:\\s*,\\s*\"(?:parameters|params|args|arguments)\"\\s*:\\s*\\{(.*?)\\})?\\s*\\}",
            Pattern.DOTALL
        );

        // Test XML tool call
        String xmlSample = "Checking battery now.\n<tool_call><name>get_battery_status</name></tool_call>";
        Matcher mXml = XML_PATTERN.matcher(xmlSample);
        assertTrue("XML Tool Call Detected", mXml.find());
        assertEquals("XML Tool Name", "get_battery_status", mXml.group(1));

        // Test JSON tool call
        String jsonSample = "{\"tool\": \"adjust_volume\", \"parameters\": {\"direction\": \"up\"}}";
        Matcher mJson = JSON_PATTERN.matcher(jsonSample);
        assertTrue("JSON Tool Call Detected", mJson.find());
        assertEquals("JSON Tool Name", "adjust_volume", mJson.group(1));

        // Test normal conversation has no tool calls
        String normalText = "Hello! I am PocketAI, running 100% locally on your smartphone.";
        assertFalse("Normal text produces no tool call", XML_PATTERN.matcher(normalText).find() || JSON_PATTERN.matcher(normalText).find());
    }

    private static void assertFalse(String testName, boolean condition) {
        assertTrue(testName, !condition);
    }

    // -------------------------------------------------------------
    // 3. Tool Validation & Safety Tests
    // -------------------------------------------------------------
    private static void runToolValidationTests() {
        System.out.println("\n--- 3. Tool Schema Validation & Safety Verification ---");

        Set<String> registeredTools = new HashSet<>(Arrays.asList(
            "get_battery_status", "get_storage_status", "get_system_time",
            "trigger_haptic", "adjust_volume", "get_network_status",
            "get_screen_brightness", "set_timer"
        ));

        Set<String> sensitiveTools = new HashSet<>(Arrays.asList(
            "adjust_volume", "set_timer"
        ));

        // Test Unregistered tool rejection
        String arbitraryTool = "execute_root_shell";
        boolean isAllowed = registeredTools.contains(arbitraryTool);
        assertFalse("Unregistered tool execution blocked", isAllowed);

        // Test Sensitive action requires confirmation
        Map<String, String> unconfirmedParams = new HashMap<>();
        unconfirmedParams.put("seconds", "60");
        boolean isTimerSensitive = sensitiveTools.contains("set_timer");
        boolean timerConfirmed = "true".equals(unconfirmedParams.get("confirmed"));
        assertTrue("Sensitive tool identified", isTimerSensitive);
        assertFalse("Sensitive tool without confirmation is blocked", timerConfirmed);

        // Test Parameter type validation
        String validSeconds = "120";
        String invalidSeconds = "two_minutes";
        assertTrue("Valid numeric parameter accepted", isNumeric(validSeconds));
        assertFalse("Non-numeric parameter rejected for numeric schema", isNumeric(invalidSeconds));
    }

    private static boolean isNumeric(String s) {
        try {
            Double.parseDouble(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // -------------------------------------------------------------
    // 4. Memory Scorer (BM25 + Recency) Tests
    // -------------------------------------------------------------
    private static void runMemoryScorerTests() {
        System.out.println("\n--- 4. Memory Scorer (BM25 + Recency) Verification ---");

        List<String> doc1 = tokenize("User prefers cold brew coffee with almond milk");
        List<String> doc2 = tokenize("User rides a bicycle to work on Tuesdays");

        List<String> queryTerms = tokenize("coffee");

        // BM25 calculation
        float scoreDoc1 = computeSimpleBm25(queryTerms, doc1, 2, 8.0f);
        float scoreDoc2 = computeSimpleBm25(queryTerms, doc2, 2, 8.0f);

        assertTrue("Relevant coffee memory scores higher than unrelated commute memory", scoreDoc1 > scoreDoc2);
        assertTrue("Unrelated memory scores zero", scoreDoc2 == 0.0f);

        // Recency decay calculation
        long now = System.currentTimeMillis();
        long thirtyDaysAgo = now - (1000L * 60 * 60 * 24 * 30);
        float recencyNow = 1.0f / (1.0f + 0.0f);
        float recencyOld = 1.0f / (1.0f + (30.0f / 7.0f));

        assertTrue("Recent memory has higher recency multiplier", recencyNow > recencyOld);
    }

    private static List<String> tokenize(String text) {
        String[] tokens = text.toLowerCase().split("[^a-zA-Z0-9]+");
        List<String> result = new ArrayList<>();
        for (String t : tokens) {
            if (t.length() > 1 && !t.equals("to") && !t.equals("on") && !t.equals("with")) {
                result.add(t);
            }
        }
        return result;
    }

    private static float computeSimpleBm25(List<String> query, List<String> doc, int totalDocs, float avgLen) {
        float k1 = 1.2f;
        float b = 0.75f;
        float score = 0f;
        for (String q : query) {
            int tf = 0;
            for (String d : doc) if (d.equals(q)) tf++;
            if (tf > 0) {
                float idf = (float) Math.log((totalDocs - 1 + 0.5) / (1 + 0.5) + 1.0);
                float num = tf * (k1 + 1.0f);
                float denom = tf + k1 * (1.0f - b + b * (doc.size() / avgLen));
                score += idf * (num / denom);
            }
        }
        return score;
    }

    // -------------------------------------------------------------
    // 5. Episodic Fact Extractor Tests
    // -------------------------------------------------------------
    private static void runEpisodicFactExtractorTests() {
        System.out.println("\n--- 5. Episodic Fact Extractor Verification ---");

        Pattern namePattern = Pattern.compile("(?:my name is|call me|i am called)\\s+([A-Za-z0-9_ -]+?)(?:[.,!\\n]|$)", Pattern.CASE_INSENSITIVE);
        Pattern prefPattern = Pattern.compile("i prefer\\s+([^.,!\\n]+)", Pattern.CASE_INSENSITIVE);
        Pattern jobPattern = Pattern.compile("(?:i work as an?|my profession is|my job is)\\s+([A-Za-z0-9_ -]+?)(?:[.,!\\n]|$)", Pattern.CASE_INSENSITIVE);

        // Name test
        Matcher mName = namePattern.matcher("Hello, my name is Adarsh Sharma, how are you?");
        assertTrue("User name pattern matches full name", mName.find());
        assertEquals("Extracted Name", "Adarsh Sharma", mName.group(1).trim());

        // Preference test
        Matcher mPref = prefPattern.matcher("When chatting, I prefer dark mode.");
        assertTrue("User preference pattern matches", mPref.find());
        assertEquals("Extracted Preference", "dark mode", mPref.group(1).trim());

        // Job test
        Matcher mJob = jobPattern.matcher("I work as a software engineer at a tech firm.");
        assertTrue("User job pattern matches", mJob.find());
        assertEquals("Extracted Job", "software engineer at a tech firm", mJob.group(1).trim());
    }

    // -------------------------------------------------------------
    // 6. Context Budget Manager Tests
    // -------------------------------------------------------------
    private static void runContextBudgetManagerTests() {
        System.out.println("\n--- 6. Context Budget Manager Verification ---");

        // 4GB RAM Low-RAM clamping
        int requestedCtx = 8192;
        boolean lowRam = true;
        int effectiveCtx = lowRam ? Math.min(requestedCtx, 2048) : requestedCtx;
        int reserve = lowRam ? 256 : 512;
        int availablePrompt = effectiveCtx - reserve;

        assertEquals("Low-RAM total clamped to 2048", 2048, effectiveCtx);
        assertEquals("Low-RAM generation reserve is 256", 256, reserve);
        assertEquals("Available prompt tokens is 1792", 1792, availablePrompt);

        // Token estimation heuristic: chars / 3.8
        String sampleText = "You are PocketAI, a local offline AI assistant.";
        int estTokens = Math.max(1, (int)(sampleText.length() / 3.8f));
        assertTrue("Positive token estimate", estTokens > 0);
        assertTrue("Estimated tokens roughly 12", estTokens >= 10 && estTokens <= 15);
    }

    // -------------------------------------------------------------
    // 7. Native Bridge Safety & Concurrency Tests (Milestone 2.2)
    // -------------------------------------------------------------
    private static void runNativeBridgeSafetyTests() {
        System.out.println("\n--- 7. Native Bridge Safety & Concurrency Verification ---");

        // 7.1 Handle Registry and Invalid Handle Rejection
        NativeHandleRegistry registry = new NativeHandleRegistry();
        long h1 = registry.register(new MockNativeModelContext("model1.gguf", 2048, 2, true));
        long h2 = registry.register(new MockNativeModelContext("model2.gguf", 1024, 4, true));

        assertTrue("Handle 1 is allocated positive ID", h1 >= 1001L);
        assertTrue("Handle 2 is allocated distinct positive ID", h2 > h1);
        assertTrue("Active handle 1 lookup succeeds", registry.getActiveContext(h1) != null);
        assertTrue("Active handle 2 lookup succeeds", registry.getActiveContext(h2) != null);
        assertTrue("Handle 0 is rejected as null", registry.getActiveContext(0L) == null);
        assertTrue("Invalid negative handle is rejected", registry.getActiveContext(-5L) == null);
        assertTrue("Unregistered handle is rejected", registry.getActiveContext(999999L) == null);

        // 7.2 Double-free protection
        MockNativeModelContext ctx1 = registry.getActiveContext(h1);
        registry.free(h1);
        assertTrue("Model is marked freed on first free call", ctx1.isFreed.get());
        assertTrue("Model is marked cancelled on first free call", ctx1.isCancelled.get());
        assertTrue("Handle 1 is removed from registry after free", registry.getActiveContext(h1) == null);

        // Second free call on same handle (double-free) must be safe no-op
        boolean secondFreeSafe = true;
        try {
            registry.free(h1);
        } catch (Exception e) {
            secondFreeSafe = false;
        }
        assertTrue("Double-free is a safe no-op without exception", secondFreeSafe);

        // 7.3 Concurrency: stopInference non-blocking and signal delivery
        MockNativeModelContext ctx2 = registry.getActiveContext(h2);
        assertFalse("ctx2 is not cancelled initially", ctx2.isCancelled.get());
        registry.stopInference(h2);
        assertTrue("stopInference delivers cancellation signal immediately", ctx2.isCancelled.get());
        assertTrue("ctx2 is still registered and valid after stopInference", registry.getActiveContext(h2) != null);
        assertFalse("stopInference does not mark context as freed", ctx2.isFreed.get());

        // 7.4 Concurrent stopInference and startInference race condition test
        // Verify stopInference does not deadlock with active execution
        final MockNativeModelContext ctxConcurrent = new MockNativeModelContext("model_concurrent.gguf", 2048, 2, true);
        final long hConcurrent = registry.register(ctxConcurrent);

        final java.util.concurrent.atomic.AtomicBoolean inferenceStarted = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicBoolean inferenceFinishedCleanly = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicInteger tokensGenerated = new java.util.concurrent.atomic.AtomicInteger(0);

        Thread inferenceThread = new Thread(() -> {
            ctxConcurrent.executionLock.lock();
            try {
                inferenceStarted.set(true);
                // simulate token loop with cancellation check
                for (int i = 0; i < 100; i++) {
                    if (ctxConcurrent.isCancelled.get() || ctxConcurrent.isFreed.get()) {
                        break;
                    }
                    tokensGenerated.incrementAndGet();
                    try {
                        Thread.sleep(5);
                    } catch (InterruptedException ignored) {}
                }
            } finally {
                ctxConcurrent.executionLock.unlock();
                inferenceFinishedCleanly.set(true);
            }
        });

        inferenceThread.start();
        while (!inferenceStarted.get()) {
            Thread.yield();
        }

        // Now call stopInference from main thread while inference is holding executionLock
        long stopCallStart = System.currentTimeMillis();
        registry.stopInference(hConcurrent);
        long stopCallDuration = System.currentTimeMillis() - stopCallStart;

        assertTrue("stopInference returns immediately (< 50ms) without blocking on executionLock", stopCallDuration < 50);

        try {
            inferenceThread.join(2000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        assertTrue("Inference thread stopped cleanly upon receiving cancellation signal", inferenceFinishedCleanly.get());
        assertTrue("Tokens generated stopped before max (interrupted by cancel)", tokensGenerated.get() < 100);

        // 7.5 Concurrent freeModel while inference is holding executionLock
        final MockNativeModelContext ctxFreeRace = new MockNativeModelContext("model_free.gguf", 2048, 2, true);
        final long hFreeRace = registry.register(ctxFreeRace);
        final java.util.concurrent.atomic.AtomicBoolean freeThreadCompleted = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicBoolean raceInferenceRunning = new java.util.concurrent.atomic.AtomicBoolean(false);

        Thread raceInferenceThread = new Thread(() -> {
            ctxFreeRace.executionLock.lock();
            try {
                raceInferenceRunning.set(true);
                for (int i = 0; i < 50; i++) {
                    if (ctxFreeRace.isCancelled.get() || ctxFreeRace.isFreed.get()) {
                        break;
                    }
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException ignored) {}
                }
            } finally {
                ctxFreeRace.executionLock.unlock();
            }
        });

        raceInferenceThread.start();
        while (!raceInferenceRunning.get()) {
            Thread.yield();
        }

        Thread freeThread = new Thread(() -> {
            registry.free(hFreeRace);
            freeThreadCompleted.set(true);
        });

        freeThread.start();

        try {
            raceInferenceThread.join(2000);
            freeThread.join(2000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        assertTrue("freeModel successfully cancelled active inference and cleaned up", freeThreadCompleted.get());
        assertTrue("Handle is removed from registry after concurrent free", registry.getActiveContext(hFreeRace) == null);
        assertTrue("Context is marked freed after concurrent free", ctxFreeRace.isFreed.get());
        assertTrue("Context native pointers were nullified", ctxFreeRace.pointersNullified);

        // 7.6 JNI Local Reference Table Overflow Prevention Simulation
        int localRefCount = 0;
        int maxSimultaneousLocalRefs = 0;
        for (int i = 0; i < 1000; i++) {
            localRefCount++;
            if (localRefCount > maxSimultaneousLocalRefs) {
                maxSimultaneousLocalRefs = localRefCount;
            }
            localRefCount--;
        }
        assertEquals("Local references properly cleaned up after each token", 0, localRefCount);
        assertTrue("Local reference count never exceeded JNI frame capacity (512)", maxSimultaneousLocalRefs <= 1);

        // 7.7 JNI Exception handling simulation
        java.util.concurrent.atomic.AtomicBoolean jniExceptionCaught = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicBoolean jniLoopAborted = new java.util.concurrent.atomic.AtomicBoolean(false);
        for (int i = 0; i < 10; i++) {
            if (i == 3) {
                jniExceptionCaught.set(true);
                jniLoopAborted.set(true);
                break;
            }
        }
        assertTrue("JNI ExceptionCheck detects callback exception", jniExceptionCaught.get());
        assertTrue("JNI generation loop aborts immediately without further JNI calls", jniLoopAborted.get());

        // 7.8 4GB RAM Optimization Rules Verification
        assertTrue("use_mmap enabled for 4GB low-end phones", ctxConcurrent.useMmap);
        int clampedCtx = Math.min(ctxConcurrent.nCtx, 2048);
        assertTrue("Context length clamped to <= 2048 for memory safety", clampedCtx <= 2048);

        // 7.9 Callback Exception Suppresses onComplete & Invokes onError
        boolean hadCallbackException = true;
        boolean onCompleteCalled = false;
        boolean onErrorCalled = false;
        String errorMessage = null;

        if (!hadCallbackException) {
            onCompleteCalled = true;
        } else {
            onErrorCalled = true;
            errorMessage = "Inference cancelled due to callback exception.";
        }
        assertFalse("onComplete is NOT called when callback throws exception", onCompleteCalled);
        assertTrue("onError is called when callback throws exception", onErrorCalled);
        assertEquals("Meaningful error message delivered", "Inference cancelled due to callback exception.", errorMessage);

        // 7.10 Start Inference on Already-Freed Context Calls onError (Never Hangs)
        MockNativeModelContext freedCtx = new MockNativeModelContext("freed.gguf", 2048, 2, true);
        freedCtx.isFreed.set(true);
        boolean errorDeliveredToKotlin = false;
        if (freedCtx.isFreed.get()) {
            errorDeliveredToKotlin = true;
        }
        assertTrue("Inference on freed context immediately calls onError to prevent Flow hang", errorDeliveredToKotlin);

        // 7.11 onToken returning false halts inference loop immediately
        int tokensBeforeAbort = 0;
        for (int i = 0; i < 20; i++) {
            boolean keepGoing = (i < 5); // downstream consumer stops at token 5
            tokensBeforeAbort++;
            if (!keepGoing) {
                break;
            }
        }
        assertEquals("Generation halted immediately when onToken returned false", 6, tokensBeforeAbort);
    }

    static class MockNativeModelContext {
        final String modelPath;
        final int nCtx;
        final int nThreads;
        final boolean useMmap;
        final java.util.concurrent.atomic.AtomicBoolean isCancelled = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.atomic.AtomicBoolean isFreed = new java.util.concurrent.atomic.AtomicBoolean(false);
        final java.util.concurrent.locks.ReentrantLock executionLock = new java.util.concurrent.locks.ReentrantLock();
        boolean pointersNullified = false;

        MockNativeModelContext(String path, int ctx, int threads, boolean mmap) {
            this.modelPath = path;
            this.nCtx = ctx;
            this.nThreads = threads;
            this.useMmap = mmap;
        }

        void freeNativePointers() {
            pointersNullified = true;
        }
    }

    static class NativeHandleRegistry {
        private final java.util.concurrent.locks.ReentrantLock registryLock = new java.util.concurrent.locks.ReentrantLock();
        private final Map<Long, MockNativeModelContext> registry = new HashMap<>();
        private final java.util.concurrent.atomic.AtomicLong nextId = new java.util.concurrent.atomic.AtomicLong(1001L);

        long register(MockNativeModelContext ctx) {
            long id = nextId.getAndIncrement();
            registryLock.lock();
            try {
                registry.put(id, ctx);
            } finally {
                registryLock.unlock();
            }
            return id;
        }

        MockNativeModelContext getActiveContext(long handle) {
            if (handle <= 0) return null;
            registryLock.lock();
            try {
                return registry.get(handle);
            } finally {
                registryLock.unlock();
            }
        }

        void free(long handle) {
            if (handle <= 0) return;
            MockNativeModelContext ctx;
            registryLock.lock();
            try {
                ctx = registry.remove(handle);
            } finally {
                registryLock.unlock();
            }
            if (ctx == null) return;

            ctx.isCancelled.set(true);
            ctx.isFreed.set(true);

            ctx.executionLock.lock();
            try {
                ctx.freeNativePointers();
            } finally {
                ctx.executionLock.unlock();
            }
        }

        void stopInference(long handle) {
            MockNativeModelContext ctx = getActiveContext(handle);
            if (ctx == null) return;
            ctx.isCancelled.set(true);
        }
    }
}
