package com.cataiyst.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DataViewsTest {

    @Test
    fun `csv honours quotes commas and newlines`() {
        val text = "name,note\n\"Ada, A.\",\"line1\nline2\"\nBob,plain"
        val table = DataViews.table(text)
        assertEquals(
            listOf(
                listOf("name", "note"),
                listOf("Ada, A.", "line1\nline2"),
                listOf("Bob", "plain"),
            ),
            table.rows,
        )
        assertTrue(!table.truncated)
    }

    @Test
    fun `doubled quotes are one quote`() {
        val table = DataViews.table("a,\"say \"\"hi\"\"\"")
        assertEquals(listOf("a", "say \"hi\""), table.rows.single())
    }

    @Test
    fun `rows and columns are capped`() {
        val manyRows = (1..10).joinToString("\n") { "r$it,c" }
        val byRows = DataViews.table(manyRows, maxRows = 3)
        assertEquals(3, byRows.rows.size)
        assertTrue(byRows.truncated)

        val wide = "1,2,3,4,5"
        val byCols = DataViews.table(wide, maxCols = 2)
        assertEquals(listOf("1", "2"), byCols.rows.single())
        assertTrue(byCols.truncated)
    }

    @Test
    fun `json tree turns structure into labels and leaves`() {
        val tree = DataViews.tree("""{"a":1,"b":{"c":[10,20]}}""")
        assertEquals(listOf("a", "b"), tree.map { it.label })
        assertEquals("1", tree[0].value)
        val b = tree[1]
        assertEquals("c", b.children.single().label)
        assertEquals(listOf("[0]", "[1]"), b.children.single().children.map { it.label })
    }

    @Test
    fun `json form flattens one level and keeps nested values short`() {
        val fields = DataViews.form("""{"name":"Ada","tags":[1,2],"flag":true}""")
        assertEquals(listOf("name", "tags", "flag"), fields.map { it.name })
        assertEquals("Ada", fields[0].value)
        assertEquals("[1,2]", fields[1].value)
        assertEquals("true", fields[2].value)
    }

    @Test
    fun `invalid json yields nothing rather than throwing`() {
        assertTrue(DataViews.tree("{oops").isEmpty())
        assertTrue(DataViews.form("[]").isEmpty())
    }
}