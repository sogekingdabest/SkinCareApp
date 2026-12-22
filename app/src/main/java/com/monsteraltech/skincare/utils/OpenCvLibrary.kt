package com.monsteraltech.skincare.utils

import android.util.Log
import androidx.annotation.WorkerThread
import javax.inject.Inject
import javax.inject.Singleton
import org.opencv.android.OpenCVLoader

/**
 * Único punto de carga de la biblioteca nativa de OpenCV.
 *
 * La pide cada componente que crea imágenes de OpenCV, justo antes de usarla: Android puede
 * restaurar cualquier pantalla en un proceso nuevo, así que ninguna puede confiar en que otra la
 * haya cargado antes. Solo se carga la primera vez y siempre fuera del hilo principal.
 */
@Singleton
class OpenCvLibrary internal constructor(private val loadNative: () -> Boolean) {
    @Inject constructor() : this(OpenCVLoader::initLocal)

    @Volatile private var loaded = false

    /** Devuelve si OpenCV se puede usar. Un fallo no se recuerda: la siguiente llamada reintenta. */
    @WorkerThread
    fun load(): Boolean = loaded || synchronized(this) {
        if (!loaded) loaded = tryLoad()
        loaded
    }

    /** Como [load], pero falla igual que lo haría la primera llamada nativa sin la biblioteca. */
    @WorkerThread
    fun requireLoaded() {
        if (!load()) throw UnsatisfiedLinkError("OpenCV no disponible")
    }

    private fun tryLoad(): Boolean {
        val failure = try {
            if (loadNative()) return true
            null
        } catch (error: LinkageError) {
            error
        } catch (error: Exception) {
            error
        }
        Log.e(TAG, "No se pudo cargar OpenCV", failure)
        return false
    }

    private companion object { const val TAG = "OpenCvLibrary" }
}
