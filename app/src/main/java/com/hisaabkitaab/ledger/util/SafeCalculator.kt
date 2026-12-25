package com.hisaabkitaab.ledger.util

import kotlin.math.roundToLong

/**
 * Canonical token-based arithmetic evaluator (no eval / script engine).
 * Eliminates the digit-concatenation bug after pressing '=' or chaining operators.
 */
data class CalcEvalResult(
    val ok: Boolean,
    val value: Double = 0.0,
    val hasOperator: Boolean = false,
    val error: String? = null
)

data class CalcState(
    val tokens: List<String> = emptyList(),
    val justEvaluated: Boolean = false,
    val memoryPaise: Long = 0L
) {
    val displayExpression: String
        get() = if (tokens.isEmpty()) "0" else tokens.joinToString(" ")

    fun evaluate(): CalcEvalResult = SafeCalculator.eval(tokens)
}

object SafeCalculator {
    private val ops = setOf("+", "-", "×", "÷")
    private val prec = mapOf("+" to 1, "-" to 1, "×" to 2, "÷" to 2)

    fun isOp(token: String): Boolean = token in ops

    fun onKey(state: CalcState, key: String): CalcState {
        return when (key) {
            "C" -> state.copy(tokens = emptyList(), justEvaluated = false)
            "MC" -> state.copy(memoryPaise = 0L)
            "M+" -> {
                val res = eval(state.tokens)
                if (!res.ok) state else state.copy(memoryPaise = state.memoryPaise + (res.value * 100.0).roundToLong())
            }
            "M-" -> {
                val res = eval(state.tokens)
                if (!res.ok) state else state.copy(memoryPaise = state.memoryPaise - (res.value * 100.0).roundToLong())
            }
            "MR" -> {
                val rupees = (kotlin.math.abs(state.memoryPaise) / 100.0)
                val clean = formatNumber(rupees)
                state.copy(tokens = listOf(clean), justEvaluated = true)
            }
            "BACK" -> {
                if (state.tokens.isEmpty()) return state
                val updated = state.tokens.toMutableList()
                val last = updated.last()
                if (isOp(last) || last.length <= 1) {
                    updated.removeAt(updated.lastIndex)
                } else {
                    updated[updated.lastIndex] = last.dropLast(1)
                }
                state.copy(tokens = updated, justEvaluated = false)
            }
            "=" -> {
                val res = eval(state.tokens)
                if (!res.ok) return state
                state.copy(tokens = listOf(formatNumber(res.value)), justEvaluated = true)
            }
            "%" -> {
                if (state.tokens.isEmpty()) return state
                val last = state.tokens.last()
                if (isOp(last)) return state
                val num = last.toDoubleOrNull() ?: return state
                val updated = state.tokens.toMutableList()
                if (updated.size >= 3 && (updated[updated.lastIndex - 1] == "+" || updated[updated.lastIndex - 1] == "-")) {
                    val base = eval(updated.subList(0, updated.lastIndex - 1))
                    if (base.ok) {
                        updated[updated.lastIndex] = formatNumber(base.value * num / 100.0)
                    }
                } else {
                    updated[updated.lastIndex] = formatNumber(num / 100.0, 4)
                }
                state.copy(tokens = updated, justEvaluated = false)
            }
            in ops -> {
                if (state.tokens.isEmpty()) return state
                val updated = state.tokens.toMutableList()
                if (isOp(updated.last())) {
                    updated[updated.lastIndex] = key
                } else {
                    updated.add(key)
                }
                state.copy(tokens = updated, justEvaluated = false)
            }
            else -> { // Digit or '.'
                if (state.justEvaluated) {
                    val next = if (key == ".") "0." else key
                    return state.copy(tokens = listOf(next), justEvaluated = false)
                }
                val updated = state.tokens.toMutableList()
                if (updated.isEmpty() || isOp(updated.last())) {
                    updated.add(if (key == ".") "0." else key)
                } else {
                    val cur = updated.last()
                    if (key == "." && cur.contains(".")) return state
                    val next = when {
                        cur == "0" && key != "." -> key
                        cur.length < 12 -> cur + key
                        else -> cur
                    }
                    updated[updated.lastIndex] = next
                }
                state.copy(tokens = updated, justEvaluated = false)
            }
        }
    }

    fun eval(rawTokens: List<String>): CalcEvalResult {
        val toks = rawTokens.toMutableList()
        while (toks.isNotEmpty() && isOp(toks.last())) toks.removeAt(toks.lastIndex)
        if (toks.isEmpty()) return CalcEvalResult(ok = true, value = 0.0, hasOperator = false)

        val output = mutableListOf<String>()
        val opStack = ArrayDeque<String>()
        var hasOp = false

        for (t in toks) {
            if (!isOp(t)) {
                if (t.toDoubleOrNull() == null) return CalcEvalResult(ok = false, error = "Invalid number")
                output.add(t)
            } else {
                hasOp = true
                while (opStack.isNotEmpty() && (prec[opStack.last()] ?: 0) >= (prec[t] ?: 0)) {
                    output.add(opStack.removeLast())
                }
                opStack.addLast(t)
            }
        }
        while (opStack.isNotEmpty()) output.add(opStack.removeLast())

        val stack = ArrayDeque<Double>()
        for (t in output) {
            if (!isOp(t)) {
                stack.addLast(t.toDouble())
            } else {
                if (stack.size < 2) return CalcEvalResult(ok = false, error = "Invalid expression")
                val b = stack.removeLast()
                val a = stack.removeLast()
                val r = when (t) {
                    "+" -> a + b
                    "-" -> a - b
                    "×" -> a * b
                    "÷" -> {
                        if (b == 0.0) return CalcEvalResult(ok = false, error = "Cannot divide by 0")
                        a / b
                    }
                    else -> return CalcEvalResult(ok = false, error = "Unknown operator")
                }
                stack.addLast(r)
            }
        }
        val finalVal = stack.lastOrNull() ?: 0.0
        if (!finalVal.isFinite()) return CalcEvalResult(ok = false, error = "Invalid result")
        val rounded = (finalVal * 100.0).roundToLong() / 100.0
        return CalcEvalResult(ok = true, value = rounded, hasOperator = hasOp)
    }

    private fun formatNumber(value: Double, maxDecimals: Int = 2): String {
        val factor = if (maxDecimals == 4) 10000.0 else 100.0
        val rounded = (value * factor).roundToLong() / factor
        return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
    }
}
