/**
 * HttpResult.kt — Contrato único de resultados de red para los clientes del Carpincho.
 *
 * Modela de forma explícita éxitos y fallos (`Ok`, `Unauthorized`, `NotFound`, `HttpError`,
 * `Timeout`, `Offline`, `Malformed`) evitando devolver `null` o `false` sin causa, y centraliza
 * el mapeo a mensajes claros para la UI.
 *
 * Uso: devolver `HttpResult<T>` desde clientes HTTP y consumir con `when` o `toUserMessage()`.
 */
package ar.carpincho.plaympv.core.network

sealed interface ServiceConnectionOutcome {
    data class Success(
        val apiBaseUrl: String,
        val serverAlias: String,
    ) : ServiceConnectionOutcome

    data class Failed(
        val mensaje: String,
    ) : ServiceConnectionOutcome
}

sealed interface HttpResult<out T> {
    data class Ok<T>(
        val value: T,
    ) : HttpResult<T>

    data class Unauthorized(
        val code: Int = 401,
        val detail: String? = null,
    ) : HttpResult<Nothing>

    data class NotFound(
        val detail: String? = null,
    ) : HttpResult<Nothing>

    data class HttpError(
        val code: Int,
        val detail: String? = null,
    ) : HttpResult<Nothing>

    data class Timeout(
        val cause: Throwable? = null,
    ) : HttpResult<Nothing>

    data class Offline(
        val cause: Throwable? = null,
    ) : HttpResult<Nothing>

    data class Malformed(
        val cause: Throwable? = null,
    ) : HttpResult<Nothing>
}

fun <T> HttpResult<T>.getOrNull(): T? = (this as? HttpResult.Ok)?.value

inline fun <T, R> HttpResult<T>.map(transform: (T) -> R): HttpResult<R> =
    when (this) {
        is HttpResult.Ok -> HttpResult.Ok(transform(value))
        is HttpResult.Unauthorized -> this
        is HttpResult.NotFound -> this
        is HttpResult.HttpError -> this
        is HttpResult.Timeout -> this
        is HttpResult.Offline -> this
        is HttpResult.Malformed -> this
    }

fun HttpResult<*>.toUserMessage(): String =
    when (this) {
        is HttpResult.Ok -> ""
        is HttpResult.Unauthorized -> "Sin permiso o credenciales inválidas (HTTP $code)"
        is HttpResult.NotFound -> "No se encontró el recurso en el servidor (404)"
        is HttpResult.HttpError -> "Error del servidor (HTTP $code)"
        is HttpResult.Timeout -> "Se agotó el tiempo de espera del servidor"
        is HttpResult.Offline -> "Sin conexión con el servidor"
        is HttpResult.Malformed -> "Respuesta inválida del servidor"
    }
