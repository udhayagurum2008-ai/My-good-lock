package com.example.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Isolates every module behind its own SupervisorJob + CoroutineExceptionHandler + try/catch.
 * If a module fails, only THAT module is logged and disabled; shared services and sibling
 * modules continue running uninterrupted.
 */
class ModuleFaultBoundary(
    private val onRecordFault: suspend (moduleId: String, errorType: String, message: String) -> Unit,
    private val onModuleDisabled: ((moduleId: String) -> Unit)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val faultJob = SupervisorJob()
    private val fallbackHandler = CoroutineExceptionHandler { _, throwable ->
        // Never allow fault logging itself to crash the process.
        if (throwable !is CancellationException) {
            // Swallowed safely; individual module errors already recorded.
        }
    }
    private val logScope = CoroutineScope(faultJob + ioDispatcher + fallbackHandler)

    /**
     * Runs a synchronous block guarded inside the boundary for [moduleId].
     * Returns null if an exception occurred (and records/disables only that module).
     */
    fun <T> runGuarded(moduleId: String, block: () -> T): T? {
        return try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            handleFault(moduleId, t)
            null
        }
    }

    /**
     * Launches a coroutine isolated by SupervisorJob semantics ([supervisorScope]) +
     * CoroutineExceptionHandler + try/catch for [moduleId] without leaking dangling parent Jobs.
     */
    fun launchGuarded(
        moduleId: String,
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        val handler = CoroutineExceptionHandler { _, throwable ->
            if (throwable !is CancellationException) {
                handleFault(moduleId, throwable)
            }
        }
        return scope.launch(dispatcher + handler) {
            try {
                kotlinx.coroutines.supervisorScope {
                    block()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                handleFault(moduleId, t)
            }
        }
    }

    private fun handleFault(moduleId: String, throwable: Throwable) {
        val errorType = throwable::class.simpleName ?: "Throwable"
        val message = (throwable.message ?: "Unexpected module error").take(400)
        try {
            onModuleDisabled?.invoke(moduleId)
        } catch (_: Throwable) {
            // Guard callback against secondary failures.
        }
        logScope.launch {
            try {
                onRecordFault(moduleId, errorType, message)
            } catch (_: Throwable) {
                // Local fault persistence failed; do not cascade.
            }
        }
    }

    fun close() {
        faultJob.cancel()
    }
}
