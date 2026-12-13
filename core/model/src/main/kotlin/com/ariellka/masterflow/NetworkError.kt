package com.ariellka.masterflow

sealed interface NetworkError {
    data object LocalNetworkPermissionRequired : NetworkError
    data object Unauthorized : NetworkError
    data object NotFound : NetworkError
    data class Conflict(val code: String?) : NetworkError
    data class RateLimited(val retryAfterMillis: Long) : NetworkError
    data class Server(val status: Int) : NetworkError
    data object Timeout : NetworkError
    data object Connection : NetworkError
    data object InvalidData : NetworkError
    data class Unexpected(val status: Int) : NetworkError
}

class NetworkException(val error: NetworkError, cause: Throwable? = null) : Exception(null, cause)
