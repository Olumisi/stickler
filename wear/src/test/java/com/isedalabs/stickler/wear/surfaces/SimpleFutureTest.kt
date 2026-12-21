package com.isedalabs.stickler.wear.surfaces

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class SimpleFutureTest {

    private val direct = java.util.concurrent.Executor { it.run() }

    @Test
    fun set_completesOnce_andRunsListenersAddedBeforeAndAfter() {
        val future = SimpleFuture<String>()
        val calls = mutableListOf<String>()
        future.addListener({ calls += "before" }, direct)

        assertTrue(future.set("a"))
        assertFalse(future.set("b"))
        future.addListener({ calls += "after" }, direct)

        assertEquals("a", future.get())
        assertEquals(listOf("before", "after"), calls)
        assertTrue(future.isDone)
    }

    @Test(expected = ExecutionException::class)
    fun setException_isThrownFromGet() {
        SimpleFuture<String>().apply { setException(IllegalStateException()) }.get()
    }

    @Test(expected = TimeoutException::class)
    fun get_timesOutWhenNeverSet() {
        SimpleFuture<String>().get(10, TimeUnit.MILLISECONDS)
    }
}
