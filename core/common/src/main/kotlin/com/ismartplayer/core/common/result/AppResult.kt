package com.ismartplayer.core.common.result

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val message: String, val cause: Throwable? = null) : AppResult<Nothing>
}

inline fun <T> runAppCatching(block: () -> T): AppResult<T> {
    return try {
        AppResult.Success(block())
    } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
    } catch (t: Throwable) {
        AppResult.Error(t.localizedMessage ?: "An unexpected error occurred", t)
    }
}
