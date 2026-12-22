package com.monsteraltech.skincare.utils

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCvLibraryTest {
    @Test fun `se carga una sola vez aunque la pidan varios hilos a la vez`() {
        val loads = AtomicInteger()
        val library = OpenCvLibrary {
            loads.incrementAndGet()
            Thread.sleep(50)
            true
        }
        val start = CountDownLatch(1)
        val answers = java.util.concurrent.ConcurrentLinkedQueue<Boolean>()
        val threads = List(4) { thread { start.await(); answers += library.load() } }
        start.countDown()
        threads.forEach(Thread::join)
        library.requireLoaded()
        assertEquals(List(4) { true }, answers.toList())
        assertEquals(1, loads.get())
    }

    @Test fun `un fallo se avisa como motor nativo no disponible y se puede reintentar`() {
        var available = false
        val library = OpenCvLibrary { available }
        assertFalse(library.load())
        assertThrows(LinkageError::class.java) { library.requireLoaded() }
        available = true
        library.requireLoaded()
        assertTrue(library.load())
    }

    @Test fun `un error del cargador cuenta como biblioteca no disponible`() {
        assertFalse(OpenCvLibrary { throw UnsatisfiedLinkError("sin biblioteca") }.load())
        assertFalse(OpenCvLibrary { throw SecurityException("sin permiso") }.load())
    }
}
