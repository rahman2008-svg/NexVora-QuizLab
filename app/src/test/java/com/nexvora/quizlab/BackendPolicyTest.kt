package com.nexvora.quizlab

import com.nexvora.quizlab.ai.BackendKind
import com.nexvora.quizlab.ai.BackendPolicy
import com.nexvora.quizlab.ai.InferenceException
import com.nexvora.quizlab.ai.InferenceGuard
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackendPolicyTest {
  @Test fun defaultIsCpuEvenWhenModelListsGpuFirst() {
    // The catalog lists "gpu,cpu" for most models; that must NOT select the GPU backend.
    val d = BackendPolicy.decide("gpu,cpu", gpuOptIn = false, openClAvailable = true, gpuFailedBefore = false)
    assertEquals(BackendKind.CPU, d.backend)
    assertNull(d.note)
  }

  @Test fun noOpenClMeansCpuWithExplanation() {
    val d = BackendPolicy.decide("gpu,cpu", true, openClAvailable = false, gpuFailedBefore = false)
    assertEquals(BackendKind.CPU, d.backend)
    assertEquals(BackendPolicy.GPU_UNAVAILABLE_MESSAGE, d.note)
  }

  @Test fun gpuOnlyWhenOptedInListedPresentAndNotFailed() {
    assertEquals(BackendKind.GPU, BackendPolicy.decide("gpu,cpu", true, true, false).backend)
    assertEquals(BackendKind.CPU, BackendPolicy.decide("cpu", true, true, false).backend)
    assertEquals(BackendKind.CPU, BackendPolicy.decide("gpu,cpu", true, true, true).backend)
  }

  @Test fun runnabilityRequiresMatchingAccelerator() {
    val cpu = BackendPolicy.decide("gpu", false, false, false)
    assertFalse(BackendPolicy.isRunnable("gpu", cpu))
    assertTrue(BackendPolicy.isRunnable("gpu,cpu", cpu))
    assertTrue(BackendPolicy.isRunnable("gpu", BackendPolicy.decide("gpu", true, true, false)))
  }

  @Test fun openClDetectionUsesGivenPaths() {
    assertFalse(BackendPolicy.openClAvailable(listOf("/a", "/b")) { false })
    assertTrue(BackendPolicy.openClAvailable(listOf("/a", "/b")) { it == "/b" })
  }

  @Test fun listsCpuParsing() {
    assertTrue(BackendPolicy.listsCpu(" GPU , cpu "))
    assertFalse(BackendPolicy.listsCpu("gpu"))
    assertFalse(BackendPolicy.listsCpu(""))
  }

  // --- InferenceGuard: duplicate prevention, timeout, error propagation ---

  @Test fun secondConcurrentRunIsRejected() = runBlocking {
    val guard = InferenceGuard()
    val first = async { guard.run(5_000, {}) { delay(300); "one" } }
    delay(50)
    try {
      guard.run(5_000, {}) { "two" }
      fail("expected rejection")
    } catch (e: InferenceException) {
      assertTrue(e.message!!.contains("already running"))
    }
    assertEquals("one", first.await())
    assertFalse(guard.isRunning)
    assertEquals("three", guard.run(1_000, {}) { "three" })
  }

  @Test fun timeoutCallsCancelAndFailsHonestly() = runBlocking(kotlinx.coroutines.Dispatchers.Default) {
    val guard = InferenceGuard()
    var cancelled = false
    try {
      guard.run(100, { cancelled = true }) {
        // Simulates a blocking native call that returns after cancelProcess().
        while (!cancelled) Thread.sleep(10)
        "partial output that must not be returned"
      }
      fail("expected timeout")
    } catch (e: InferenceException) {
      assertTrue(e.message!!.contains("took longer"))
    }
    assertTrue(cancelled)
    assertFalse(guard.isRunning)
  }

  @Test fun errorsPropagateAndReleaseTheGuard() = runBlocking {
    val guard = InferenceGuard()
    try {
      guard.run(1_000, {}) { throw InferenceException("native crash") }
      fail()
    } catch (e: InferenceException) {
      assertEquals("native crash", e.message)
    }
    assertFalse(guard.isRunning)
    assertNotNull(guard.run(1_000, {}) { "ok" })
  }
}
