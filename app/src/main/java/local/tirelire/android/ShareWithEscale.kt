package local.tirelire.android

import android.content.Context
import android.os.Bundle
import android.os.Environment
import local.escale.integration.EscaleProvider
import local.tirelire.core.Budget
import local.tirelire.core.Data
import local.tirelire.core.Ym

/** The month for Escale's widget: `month`, with the month as `YYYY-MM` in arg, or none for the current one. */
class ShareWithEscale : EscaleProvider() {
    override fun answer(context: Context, method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "month") return null
        val out = Bundle()
        // Always from the files: a change is saved at once, and the desktop may have written since.
        val data = if (!Environment.isExternalStorageManager()) null else runCatching {
            Hub.init(context)
            Data.load(Hub.state.value.folder)
        }.getOrNull()
        out.putBoolean("ready", data != null)
        if (data == null) return out
        val home = Budget.home(data, Ym.today())
        val ym = arg?.let { Ym.parse(it) } ?: home
        out.putString("month", ym.toString())
        out.putString("previous", ym.prev().toString())
        out.putString("next", ym.next().toString())
        out.putBoolean("current", ym == home)
        if (ym !in data.months) return out // no budget for this month
        val t = Budget.totalsOf(data, ym)
        out.putBundle("amounts", Bundle().apply {
            for ((name, amount) in listOf(
                "in" to t.totalIn, "carry" to t.carry, "pay" to t.pay, "income" to t.income, "repayments" to t.repayments,
                "out" to t.totalOut, "bills" to t.bills, "cards" to t.cards, "oneoffs" to t.oneoffs, "free" to t.free,
            )) putString(name, amount.toString())
        })
        return out
    }
}
