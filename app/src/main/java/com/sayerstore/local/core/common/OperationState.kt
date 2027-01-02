package com.sayerstore.local.core.common

/**
 * A single UI state contract for asynchronous repository operations.
 * Feature ViewModels should expose this through StateFlow rather than mutable screen state.
 */
sealed interface OperationState<out T> {
    data object Idle : OperationState<Nothing>
    data object Loading : OperationState<Nothing>
    data class Success<T>(val value: T) : OperationState<T>
    data class Failure(
        val message: String,
        val retryable: Boolean = false
    ) : OperationState<Nothing>
}
