package com.tanos.inami.common

import android.content.Context
import android.widget.Toast
import com.tanos.inami.common.diagnostics.PerfDiagnostics

/** Shows a toast. The testers build writes down what it said. Main thread only. */
fun Context.showToast(text: CharSequence, long: Boolean = false): Toast {
    PerfDiagnostics.event("message") { "kind=toast text=${PerfDiagnostics.quote(text)}" }
    return Toast.makeText(this, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).also(Toast::show)
}
