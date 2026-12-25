package com.yule.morph.agent.tools

import com.yule.morph.agent.core.AgentTool
import com.yule.morph.agent.core.AgentToolEnv
import com.yule.morph.agent.core.ToolOutput
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Deterministic BigDecimal arithmetic calculator so the LLM never has to do mental math for
 * multipliers, percentages, formulas, ratios or derived numbers.
 */
class CalculateTool : AgentTool {
    override val name: String = "calculate"

    override val description: String =
        "高精度数学计算工具（验算首选）。用于计算任意加减乘除、倍数/比例、乘方、开方、百分比等数学表达式。" +
            "只要回答涉及计算得出的数字（例如「1.75 倍光速是多少公里每秒」可传表达式 \"1.75 * 299792.458\"），都必须调用本工具验算，禁止心算。"

    override val systemPromptHint: String =
        "算术、倍数、比例、乘方、单位换算推导出的最终乘除数值必须用 calculate 工具验算，严禁用心算给出结果"

    override fun parametersSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("expression", buildJsonObject {
                put("type", "string")
                put("description", "数学表达式字符串，如 \"1.75 * 299792.458\"、\"(120 - 30) / 120 * 100\" 或 \"sqrt(144)\"。支持 + - * / % ^ 括号，函数 sqrt/abs/min/max，常量 pi/e，科学计数法如 2.9979e5")
            })
        })
        put("required", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive("expression"))))
    }

    override suspend fun execute(arguments: JsonObject, env: AgentToolEnv): ToolOutput {
        val expr = (arguments["expression"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (expr.isEmpty()) {
            return ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "EMPTY_EXPRESSION")
                    put("message", "expression 不能为空，请传入数学表达式如 \"1.75 * 299792.458\"")
                }.toString(),
                summary = "算式为空"
            )
        }
        if (expr.length > 300) {
            return ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "EXPR_TOO_LONG")
                    put("message", "表达式过长（最多 300 字符），请拆成简单算式计算")
                }.toString(),
                summary = "表达式过长"
            )
        }
        return try {
            val value = SafeMathParser(expr).parse()
            val exactPlain = value.stripTrailingZeros().toPlainString()
            val compact = value.round(MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros().toPlainString()
            val resultStr = if (compact.isEmpty()) "0" else compact
            val payload = buildJsonObject {
                put("ok", true)
                put("expression", expr)
                put("result", resultStr)
                if (exactPlain != resultStr) put("resultHighPrecision", exactPlain.take(80))
                put("message", "这是程序精确计算的结果，请直接采用此数值作答，不要再自行修改或重新计算。")
            }.toString()
            ToolOutput(payloadJson = payload, summary = "$expr = $resultStr")
        } catch (e: Exception) {
            val msg = e.message?.take(160) ?: "算式格式不正确"
            ToolOutput(
                payloadJson = buildJsonObject {
                    put("ok", false)
                    put("code", "CALC_ERROR")
                    put("message", "计算失败：$msg。请检查表达式格式（数字与运算符之间用空格或标准符号），不要退回心算糊弄用户。")
                }.toString(),
                summary = "计算失败：$msg"
            )
        }
    }
}

private class SafeMathParser(private val input: String) {
    private val mc = MathContext(28, RoundingMode.HALF_UP)
    private val tokens = tokenize(input)
    private var pos = 0
    private var depth = 0

    private companion object {
        val PI: BigDecimal = BigDecimal("3.141592653589793238462643383279")
        val E: BigDecimal = BigDecimal("2.718281828459045235360287471352")
    }

    fun parse(): BigDecimal {
        val v = parseAddSub()
        if (pos < tokens.size) throw IllegalArgumentException("多余符号「${tokens[pos]}」")
        if (!v.toBigInteger().bitLength().let { it < 4096 }) throw IllegalArgumentException("数值过大")
        return v
    }

    private fun peek(): String? = tokens.getOrNull(pos)
    private fun next(): String = tokens.getOrNull(pos++) ?: throw IllegalArgumentException("算式不完整，缺少操作数")

    private fun parseAddSub(): BigDecimal {
        depth++
        if (depth > 40) throw IllegalArgumentException("括号嵌套太深")
        var left = parseTerm()
        while (true) {
            when (peek()) {
                "+" -> { next(); left = left.add(parseTerm(), mc) }
                "-" -> { next(); left = left.subtract(parseTerm(), mc) }
                else -> break
            }
        }
        depth--
        return left
    }

    private fun parseTerm(): BigDecimal {
        var left = parseFactor()
        while (true) {
            when (val t = peek()) {
                "*" -> { next(); left = left.multiply(parseFactor(), mc) }
                "/" -> {
                    next()
                    val r = parseFactor()
                    if (r.compareTo(BigDecimal.ZERO) == 0) throw IllegalArgumentException("除数不能为 0")
                    left = left.divide(r, mc)
                }
                "%" -> {
                    next()
                    val r = parseFactor()
                    if (r.compareTo(BigDecimal.ZERO) == 0) throw IllegalArgumentException("取余除数不能为 0")
                    left = left.remainder(r, mc)
                }
                // implicit multiplication: 2pi, 2(3+1), (1+2)(3+4)
                "(" -> left = left.multiply(parseFactor(), mc)
                else -> {
                    if (t != null && t.first().isLetter()) {
                        // treat identifier following operand as implicit multiply, except when it is a trailing operator (none start with letters besides funcs)
                        left = left.multiply(parseFactor(), mc)
                    } else break
                }
            }
        }
        return left
    }

    private fun parseFactor(): BigDecimal {
        // right-associative power ^
        val base = parseUnary()
        return if (peek() == "^") {
            next()
            val exp = parseFactor()
            val expInt = exp.toBigIntegerExactOrNull()
            if (expInt != null) {
                val e = expInt.toInt()
                if (e !in -10000..10000) throw IllegalArgumentException("指数超出范围（-10000..10000）")
                if (e >= 0) base.pow(e, mc) else BigDecimal.ONE.divide(base.pow(-e, mc), mc)
            } else {
                if (base.compareTo(BigDecimal.ZERO) < 0) throw IllegalArgumentException("负数不能取非整数次幂")
                val d = Math.pow(base.toDouble(), exp.toDouble())
                if (d.isNaN() || d.isInfinite()) throw IllegalArgumentException("乘方结果超出范围")
                BigDecimal(d, mc)
            }
        } else base
    }

    private fun parseUnary(): BigDecimal = when (peek()) {
        "-" -> { next(); parseUnary().negate() }
        "+" -> { next(); parseUnary() }
        else -> parsePrimary()
    }

    private fun parsePrimary(): BigDecimal {
        val t = next()
        if (t == "(") {
            val v = parseAddSub()
            if (next() != ")") throw IllegalArgumentException("缺少右括号 )")
            return v
        }
        if (t.first().isDigit() || t.first() == '.') {
            return BigDecimal(t)
        }
        if (t.first().isLetter()) {
            val ident = t.lowercase()
            if (ident == "pi" || ident == "π") return PI
            if (ident == "e") return E
            if (peek() != "(") throw IllegalArgumentException("未知标识符「$t」（仅支持常量 pi/e 与函数 sqrt/abs/min/max）")
            next() // consume (
            val args = mutableListOf<BigDecimal>()
            if (peek() != ")") {
                args.add(parseAddSub())
                while (peek() == ",") {
                    next()
                    args.add(parseAddSub())
                }
            }
            if (next() != ")") throw IllegalArgumentException("函数调用缺少右括号")
            return when (ident) {
                "sqrt" -> {
                    requireArgs(args, 1, "sqrt")
                    val x = args[0]
                    if (x.compareTo(BigDecimal.ZERO) < 0) throw IllegalArgumentException("sqrt 不能对负数开方")
                    BigDecimal(Math.sqrt(x.toDouble()), mc)
                }
                "abs" -> {
                    requireArgs(args, 1, "abs")
                    args[0].abs()
                }
                "min" -> {
                    requireArgs(args, 2, "min")
                    if (args[0] < args[1]) args[0] else args[1]
                }
                "max" -> {
                    requireArgs(args, 2, "max")
                    if (args[0] > args[1]) args[0] else args[1]
                }
                else -> throw IllegalArgumentException("不支持的函数「$ident」（支持 sqrt/abs/min/max）")
            }
        }
        throw IllegalArgumentException("意外的符号「$t」")
    }

    private fun requireArgs(args: List<BigDecimal>, n: Int, fn: String) {
        if (args.size != n) throw IllegalArgumentException("函数 $fn 需要 $n 个参数")
    }

    private fun BigDecimal.toBigIntegerExactOrNull() = try {
        stripTrailingZeros().let { if (it.scale() <= 0) it.toBigIntegerExact() else null }
    } catch (_: ArithmeticException) {
        null
    }

    private fun tokenize(s: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch.isWhitespace()) { i++; continue }
            if (ch in "+-*/%^(),·×÷") {
                val mapped = when (ch) {
                    '·', '×' -> "*"
                    '÷' -> "/"
                    else -> ch.toString()
                }
                out.add(mapped)
                i++
                continue
            }
            if (ch.isDigit() || ch == '.') {
                val start = i
                var dotSeen = false
                while (i < s.length && (s[i].isDigit() || (s[i] == '.' && !dotSeen))) {
                    if (s[i] == '.') dotSeen = true
                    i++
                }
                if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                    val save = i
                    i++
                    if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                    val digitsStart = i
                    while (i < s.length && s[i].isDigit()) i++
                    if (digitsStart == i) i = save // not scientific notation, roll back to letter (e constant)
                }
                val numStr = s.substring(start, i)
                if (numStr == ".") throw IllegalArgumentException("小数点缺少数字")
                out.add(numStr)
                continue
            }
            if (ch.isLetter() || ch == 'π') {
                val start = i
                while (i < s.length && (s[i].isLetter() || s[i] == 'π')) i++
                out.add(s.substring(start, i))
                continue
            }
            throw IllegalArgumentException("无法识别的字符「$ch」")
        }
        return out
    }
}
