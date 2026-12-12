package com.cataiyst.editor.highlight

/**
 * Which vocabulary applies to a path.
 *
 * Extension-only on purpose: there is no language server yet, so a file's name is the only honest
 * claim available about its grammar. Unknown extensions return null and the editor stays plain
 * rather than guessing wrong for every line.
 */
object Languages {

    fun forPath(path: String): LanguageSpec? {
        val name = path.substringAfterLast('/').lowercase()
        val extension = name.substringAfterLast('.', "")
        return when (extension) {
            "kt", "kts" -> KOTLIN
            "java" -> JAVA
            "js", "jsx", "mjs", "cjs" -> JAVASCRIPT
            "ts", "tsx" -> TYPESCRIPT
            "py", "pyw" -> PYTHON
            "rs" -> RUST
            "go" -> GO
            "c", "h" -> C
            "cc", "cpp", "cxx", "hpp", "hh" -> CPP
            "sh", "bash", "zsh" -> SHELL
            "json" -> JSON
            "yaml", "yml" -> YAML
            "toml" -> TOML
            "xml", "html", "htm", "svg" -> MARKUP
            "css", "scss", "less" -> CSS
            else -> null
        }
    }

    private val KOTLIN = LanguageSpec(
        keywords = setOf(
            "package", "import", "class", "interface", "object", "fun", "val", "var", "typealias",
            "constructor", "init", "this", "super", "if", "else", "when", "for", "while", "do",
            "return", "break", "continue", "throw", "try", "catch", "finally", "is", "as", "in",
            "out", "by", "where", "private", "protected", "internal", "public", "open", "final",
            "abstract", "sealed", "data", "enum", "annotation", "companion", "inline", "noinline",
            "crossinline", "suspend", "override", "lateinit", "const", "vararg", "reified", "true",
            "false", "null", "it", "field",
        ),
        charLiterals = true,
    )

    private val JAVA = LanguageSpec(
        keywords = setOf(
            "package", "import", "class", "interface", "enum", "record", "extends", "implements",
            "public", "private", "protected", "static", "final", "abstract", "synchronized",
            "volatile", "transient", "native", "void", "boolean", "byte", "short", "int", "long",
            "float", "double", "char", "if", "else", "switch", "case", "default", "for", "while",
            "do", "return", "break", "continue", "throw", "throws", "try", "catch", "finally",
            "new", "this", "super", "instanceof", "true", "false", "null", "var",
        ),
        charLiterals = true,
    )

    private val JAVASCRIPT = LanguageSpec(
        keywords = setOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while", "do",
            "switch", "case", "default", "break", "continue", "class", "extends", "new", "this",
            "super", "import", "export", "from", "as", "try", "catch", "finally", "throw",
            "typeof", "instanceof", "in", "of", "async", "await", "yield", "true", "false",
            "null", "undefined", "void", "delete",
        ),
        strings = listOf('"', '\'', '`'),
    )

    private val TYPESCRIPT = LanguageSpec(
        keywords = JAVASCRIPT.keywords + setOf(
            "interface", "type", "enum", "namespace", "declare", "readonly", "public", "private",
            "protected", "abstract", "implements", "keyof", "satisfies", "never", "unknown", "any",
            "string", "number", "boolean", "symbol", "object",
        ),
        strings = listOf('"', '\'', '`'),
    )

    private val PYTHON = LanguageSpec(
        keywords = setOf(
            "def", "class", "return", "if", "elif", "else", "for", "while", "break", "continue",
            "import", "from", "as", "try", "except", "finally", "raise", "with", "lambda", "pass",
            "global", "nonlocal", "assert", "yield", "async", "await", "in", "is", "not", "and",
            "or", "None", "True", "False", "self",
        ),
        lineComments = listOf("#"),
        blockComment = null,
        strings = listOf('"', '\''),
    )

    private val RUST = LanguageSpec(
        keywords = setOf(
            "fn", "let", "mut", "const", "static", "struct", "enum", "trait", "impl", "mod", "use",
            "pub", "crate", "super", "self", "Self", "where", "for", "in", "if", "else", "match",
            "while", "loop", "return", "break", "continue", "move", "ref", "as", "dyn", "async",
            "await", "unsafe", "extern", "type", "true", "false",
        ),
    )

    private val GO = LanguageSpec(
        keywords = setOf(
            "package", "import", "func", "var", "const", "type", "struct", "interface", "map",
            "chan", "go", "defer", "select", "case", "default", "if", "else", "for", "range",
            "switch", "return", "break", "continue", "fallthrough", "goto", "true", "false", "nil",
            "int", "int64", "float64", "string", "bool", "byte", "rune", "error",
        ),
        strings = listOf('"', '`'),
    )

    private val C = LanguageSpec(
        keywords = setOf(
            "auto", "break", "case", "char", "const", "continue", "default", "do", "double",
            "else", "enum", "extern", "float", "for", "goto", "if", "inline", "int", "long",
            "register", "restrict", "return", "short", "signed", "sizeof", "static", "struct",
            "switch", "typedef", "union", "unsigned", "void", "volatile", "while",
        ),
        charLiterals = true,
    )

    private val CPP = LanguageSpec(
        keywords = C.keywords + setOf(
            "class", "namespace", "template", "typename", "public", "private", "protected",
            "virtual", "override", "final", "constexpr", "nullptr", "new", "delete", "this",
            "using", "auto", "decltype", "noexcept", "static_cast", "dynamic_cast", "try",
            "catch", "throw", "bool", "true", "false", "friend", "operator",
        ),
        charLiterals = true,
    )

    private val SHELL = LanguageSpec(
        keywords = setOf(
            "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case",
            "esac", "function", "in", "select", "time", "return", "break", "continue", "local",
            "export", "readonly", "declare", "unset", "shift", "source", "alias", "echo", "set",
        ),
        lineComments = listOf("#"),
        blockComment = null,
        strings = listOf('"', '\''),
        numbers = false,
    )

    private val JSON = LanguageSpec(
        keywords = setOf("true", "false", "null"),
        lineComments = emptyList(),
        blockComment = null,
        strings = listOf('"'),
        numbers = true,
    )

    private val YAML = LanguageSpec(
        keywords = setOf("true", "false", "null", "yes", "no", "on", "off"),
        lineComments = listOf("#"),
        blockComment = null,
        strings = listOf('"', '\''),
        numbers = false,
    )

    private val TOML = LanguageSpec(
        keywords = setOf("true", "false"),
        lineComments = listOf("#"),
        blockComment = null,
        strings = listOf('"', '\''),
        numbers = false,
    )

    private val MARKUP = LanguageSpec(
        keywords = emptySet(),
        lineComments = emptyList(),
        blockComment = Pair("<!--", "-->"),
        strings = listOf('"', '\''),
        numbers = false,
    )

    private val CSS = LanguageSpec(
        keywords = setOf(
            "important", "media", "supports", "import", "keyframes", "font-face", "from", "to",
            "and", "not", "only", "auto", "none", "inherit", "initial", "unset",
        ),
        blockComment = Pair("/*", "*/"),
        strings = listOf('"', '\''),
    )
}