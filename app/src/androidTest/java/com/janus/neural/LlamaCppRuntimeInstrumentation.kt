package com.janus.neural

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import java.io.File

/**
 * Isolated zero-dependency Android ARM64 instrumentation test for Phase 1 JNI validation.
 * Does NOT modify production UI, J-GOV, J-IDN, J-MEM, J-CGF, J-COR, or OllamaAdapter.
 *
 * Run on device:
 *   adb shell am instrument -w com.janus.core.debug.test/com.janus.neural.LlamaCppRuntimeInstrumentation
 */
class LlamaCppRuntimeInstrumentation : Instrumentation() {

    private val results = StringBuilder()
    private var passed = 0
    private var failed = 0

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val engine = LlamaCppEngine()
        try {
            // 1. Native library load & runtime info
            val caps = engine.capabilities()
            check("T1_load_libjanus_llama", caps.nativeLibraryLoaded, "runtimeInfo=${caps.runtimeInfo}")
            check("T2_runtime_info_non_empty", caps.runtimeInfo.contains("llama.cpp JNI"), caps.runtimeInfo)

            // 2. Reject loadModel / generateStream before init
            val preLoad = engine.loadModel("m1", "/nonexistent.gguf")
            check("T3_reject_load_before_init", !preLoad.ok, preLoad.message)
            val (preGen, _) = engine.generateStream(InferenceRequest("m1", "sys", "ciao")) {}
            check("T4_reject_generate_before_init", !preGen.ok, preGen.providerLabel)

            // 3. nativeInit() and idempotent repeated init
            check("T5_native_init", engine.initialize() && engine.isInitialized(), "first init")
            check("T6_native_init_idempotent", engine.initialize() && engine.isInitialized(), "second init")
            val infoAfterInit = engine.capabilities().runtimeInfo
            check("T7_info_after_init", infoAfterInit.contains("backend_init=true"), infoAfterInit)

            // 4. Error handling & invalid inputs (no GGUF model needed)
            check("T8_reject_blank_model_id", !engine.loadModel("", "/tmp/x.gguf").ok, "blank modelId")
            check("T9_reject_blank_path", !engine.loadModel("m1", "").ok, "blank path")
            check("T10_reject_missing_file", !engine.loadModel("m1", "/data/local/tmp/does_not_exist.gguf").ok, "missing file")

            val tmpTxt = File(targetContext.cacheDir, "invalid_ext.txt").apply { writeText("not a gguf") }
            try {
                check("T11_reject_wrong_extension", !engine.loadModel("m1", tmpTxt.absolutePath).ok, "wrong ext")
            } finally {
                tmpTxt.delete()
            }

            check("T12_reject_bad_context", !engine.loadModel("m1", "/tmp/x.gguf", LoadConfig(contextSize = 16)).ok, "ctx=16")
            check("T13_reject_bad_threads", !engine.loadModel("m1", "/tmp/x.gguf", LoadConfig(threads = 99)).ok, "threads=99")
            check("T14_reject_bad_batch", !engine.loadModel("m1", "/tmp/x.gguf", LoadConfig(batchSize = 2048)).ok, "batch=2048")

            // 5. Cancel / unload / shutdown idempotency
            engine.cancelCurrent()
            engine.unloadModel()
            engine.close()
            check("T15_after_close_not_init", !engine.isInitialized(), "closed")
            engine.close() // repeated shutdown must not crash
            check("T16_repeated_close_safe", !engine.isInitialized(), "second close safe")

            // 6. Repeated init/info/cancel/unload/shutdown stress loop (20 cycles)
            val rt = Runtime.getRuntime()
            rt.gc()
            val memBefore = rt.totalMemory() - rt.freeMemory()
            var cycleOk = true
            repeat(20) { idx ->
                val okInit = engine.initialize()
                val info = engine.capabilities().runtimeInfo
                engine.cancelCurrent()
                engine.unloadModel()
                engine.close()
                if (!okInit || !info.contains("backend_init=true") || engine.isInitialized()) {
                    Log.e(TAG, "Cycle $idx failed: okInit=$okInit info=$info")
                    cycleOk = false
                }
            }
            rt.gc()
            val memAfter = rt.totalMemory() - rt.freeMemory()
            val deltaKb = (memAfter - memBefore) / 1024L
            check("T17_stress_20_cycles", cycleOk, "heapDeltaKb=$deltaKb")
        } catch (t: Throwable) {
            failed++
            val msg = "UNCAUGHT: ${t::class.java.simpleName}: ${t.message}"
            Log.e(TAG, msg, t)
            results.appendLine("FAIL  $msg")
        } finally {
            runCatching { engine.close() }
        }

        val summary = "JANUS Phase 1 JNI Validation: passed=$passed failed=$failed\n$results"
        Log.i(TAG, summary)
        val out = Bundle().apply {
            putString(REPORT_KEY_STREAM, summary)
            putInt("passed", passed)
            putInt("failed", failed)
        }
        finish(if (failed == 0) Activity.RESULT_OK else Activity.RESULT_CANCELED, out)
    }

    private fun check(name: String, condition: Boolean, detail: String) {
        if (condition) {
            passed++
            results.appendLine("PASS  $name ($detail)")
            Log.i(TAG, "PASS  $name ($detail)")
        } else {
            failed++
            results.appendLine("FAIL  $name ($detail)")
            Log.e(TAG, "FAIL  $name ($detail)")
        }
    }

    companion object {
        private const val TAG = "JANUS_JNI_VAL"
        private const val REPORT_KEY_STREAM = "stream"
    }
}
