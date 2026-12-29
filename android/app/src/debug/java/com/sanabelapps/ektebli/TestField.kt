package com.sanabelapps.ektebli

import android.app.Activity
import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.WindowInsets
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.autofill.inline.v1.InlineSuggestionUi

/** One text field, set up by the test. */
class TestField : Activity() {
    lateinit var field: EditText

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        field = EditText(this).apply {
            inputType = intent.getIntExtra("type", 1)
            imeOptions = intent.getIntExtra("options", 0)
            intent.getStringExtra("fill")?.let { setAutofillHints(it) }
        }
        setContentView(LinearLayout(this).apply { fitsSystemWindows = true; addView(field, LinearLayout.LayoutParams(-1, -2)) })
        field.requestFocus()
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has && Build.VERSION.SDK_INT >= 30) field.post { window.insetsController?.show(WindowInsets.Type.ime()) }
    }
}

/** Plays the password manager. */
@RequiresApi(30)
class TestFiller : AutofillService() {
    override fun onFillRequest(request: FillRequest, signal: CancellationSignal, callback: FillCallback) {
        val spec = request.inlineSuggestionsRequest?.inlinePresentationSpecs?.firstOrNull()
        val id = find(request.fillContexts.last().structure)
        if (spec == null || id == null) return callback.onSuccess(null)
        val tap = PendingIntent.getActivity(this, 0, Intent(this, TestField::class.java), PendingIntent.FLAG_IMMUTABLE)
        val slice = InlineSuggestionUi.newContentBuilder(tap).setTitle("sara@test").setContentDescription("sara@test").build().slice
        val views = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply { setTextViewText(android.R.id.text1, "sara@test") }
        @Suppress("DEPRECATION")
        callback.onSuccess(FillResponse.Builder().addDataset(Dataset.Builder().setValue(id, AutofillValue.forText("sara@test"), views, InlinePresentation(slice, spec, false)).build()).build())
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()

    private fun find(s: AssistStructure): AutofillId? {
        fun look(n: AssistStructure.ViewNode): AutofillId? = if (n.autofillHints?.contains(View.AUTOFILL_HINT_USERNAME) == true) n.autofillId else (0 until n.childCount).firstNotNullOfOrNull { look(n.getChildAt(it)) }
        return (0 until s.windowNodeCount).firstNotNullOfOrNull { look(s.getWindowNodeAt(it).rootViewNode) }
    }
}
