package com.cataiyst.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class TableData(val rows: List<List<String>>, val truncated: Boolean)

data class TreeNode(val label: String, val value: String?, val children: List<TreeNode>)

data class FormField(val name: String, val value: String)

/**
 * Read-only views over the data formats a plugin most often wants to show: CSV, JSON.
 *
 * Every parser has a hard cap. A plugin view is drawn inside the app's own frame, so "the file was
 * 40 MB" must not become "the app stopped drawing". Truncation is reported rather than silent.
 */
object DataViews {

    fun table(text: String, maxRows: Int = 200, maxCols: Int = 20): TableData {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var truncated = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                when {
                    c != '"' -> cell.append(c)
                    i + 1 < text.length && text[i + 1] == '"' -> {
                        cell.append('"')
                        i++
                    }
                    else -> quoted = false
                }
                i++
                continue
            }
            when {
                c == '"' -> {
                    quoted = true
                    i++
                }
                c == ',' -> {
                    if (row.size >= maxCols) truncated = true else row.add(cell.toString())
                    cell.clear()
                    i++
                }
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    if (row.size >= maxCols) truncated = true else row.add(cell.toString())
                    cell.clear()
                    rows.add(row)
                    row = ArrayList()
                    i++
                    if (rows.size >= maxRows) {
                        truncated = true
                        return TableData(rows, truncated = true)
                    }
                }
                else -> {
                    cell.append(c)
                    i++
                }
            }
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            if (row.size >= maxCols) truncated = true else row.add(cell.toString())
            rows.add(row)
        }
        return TableData(rows, truncated)
    }

    fun tree(text: String, maxDepth: Int = 8, maxChildren: Int = 100): List<TreeNode> {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        return children("", root, 0, maxDepth, maxChildren)
    }

    private fun children(label: String, element: JsonElement, depth: Int, maxDepth: Int, maxChildren: Int): List<TreeNode> {
        if (depth >= maxDepth) return emptyList()
        return when (element) {
            is JsonObject -> element.entries.take(maxChildren).map { (name, value) ->
                node(name, value, depth + 1, maxDepth, maxChildren)
            }

            is JsonArray -> element.take(maxChildren).mapIndexed { index, value ->
                node("[$index]", value, depth + 1, maxDepth, maxChildren)
            }

            else -> emptyList()
        }
    }

    private fun node(label: String, element: JsonElement, depth: Int, maxDepth: Int, maxChildren: Int): TreeNode =
        when (element) {
            is JsonPrimitive -> TreeNode(label, element.content, emptyList())
            else -> TreeNode(label, null, children(label, element, depth, maxDepth, maxChildren))
        }

    fun form(text: String, maxFields: Int = 100): List<FormField> {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return emptyList()
        return root.entries.take(maxFields).map { (name, value) -> FormField(name, render(value)) }
    }

    private fun render(element: JsonElement): String = when (element) {
        is JsonPrimitive -> element.content
        else -> element.toString().let { if (it.length <= 160) it else it.take(157) + "…" }
    }
}