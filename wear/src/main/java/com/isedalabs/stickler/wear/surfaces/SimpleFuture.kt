package com.isedalabs.stickler.wear.surfaces

import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * A minimal settable [ListenableFuture] for the tile service's callbacks, so we don't add
 * concurrent-futures or a Guava/coroutines bridge as a compile dependency. Completes once.
 */
internal class SimpleFuture<T> : ListenableFuture<T> {
    private val done = CountDownLatch(1)
    private val listeners = mutableListOf<Pair<Runnable, Executor>>()
    private var value: T? = null
    private var error: Throwable? = null
    private var cancelled = false

    fun set(result: T) = complete { value = result }

    fun setException(t: Throwable) = complete { error = t }

    private fun complete(store: () -> Unit): Boolean {
        val toRun = synchronized(this) {
            if (done.count == 0L) return false
            store()
            done.countDown()
            listeners.toList().also { listeners.clear() }
        }
        toRun.forEach { (listener, executor) -> executor.execute(listener) }
        return true
    }

    override fun addListener(listener: Runnable, executor: Executor) {
        val runNow = synchronized(this) {
            if (done.count == 0L) true else { listeners += listener to executor; false }
        }
        if (runNow) executor.execute(listener)
    }

    override fun cancel(mayInterruptIfRunning: Boolean): Boolean = complete { cancelled = true }

    override fun isCancelled(): Boolean = synchronized(this) { cancelled }

    override fun isDone(): Boolean = done.count == 0L

    override fun get(): T {
        done.await()
        return result()
    }

    override fun get(timeout: Long, unit: TimeUnit): T {
        if (!done.await(timeout, unit)) throw TimeoutException()
        return result()
    }

    @Suppress("UNCHECKED_CAST")
    private fun result(): T = synchronized(this) {
        if (cancelled) throw java.util.concurrent.CancellationException()
        error?.let { throw ExecutionException(it) }
        value as T
    }
}
