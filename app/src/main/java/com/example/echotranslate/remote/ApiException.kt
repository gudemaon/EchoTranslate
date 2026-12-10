package com.example.echotranslate.remote

/** API 调用的统一异常；message 为可直接展示给用户的中文说明。 */
class ApiException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 设置页「测试连接」的结果。 */
sealed interface ConnectionTestResult {
    /** 可直接展示给用户的中文说明。 */
    val message: String

    data class Success(override val message: String) : ConnectionTestResult
    data class Failure(override val message: String) : ConnectionTestResult
}