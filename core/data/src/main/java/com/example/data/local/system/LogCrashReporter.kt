package com.example.data.local.system

import com.example.util.CrashReporter
import com.example.util.Logger
import javax.inject.Inject
import javax.inject.Singleton

/** 只寫在本機紀錄，不會把任何資料傳出去。 */
@Singleton
class LogCrashReporter @Inject constructor() : CrashReporter {
    override fun setCustomKey(key: String, value: String) = Unit
    override fun setCustomKey(key: String, value: Int) = Unit
    override fun log(message: String) = Logger.d(message)
    override fun recordException(throwable: Throwable) =
        Logger.d("recordException: ${throwable.message}")
}
