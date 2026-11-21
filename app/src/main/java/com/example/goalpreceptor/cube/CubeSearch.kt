package com.example.goalpreceptor.cube

private val queryToken = Regex("""(#?)"([^"]+)"|([^\s"]+)""")

/** Matches every term against the title, or against the label when prefixed with #. */
internal fun matchingCubes(cubes: List<Cube>, query: String): List<Cube> {
    val copiedLabel = query.trim().takeIf { it.startsWith('#') && it.count { char -> char == '#' } == 1 }
        ?.drop(1)?.takeIf { '"' !in it }
    val terms = queryToken.findAll(query).mapNotNull { match ->
        val quoted = match.groups[2]?.value
        val token = quoted ?: match.groups[3]?.value.orEmpty()
        val label = match.groups[1]?.value == "#" || (quoted == null && token.startsWith('#'))
        val text = (if (label) token.trimStart('#') else token).trim()
        text.takeIf(String::isNotEmpty)?.let { label to it }
    }.toList()
    return cubes.filter { cube ->
        val cubeLabel = cube.details.label.trimStart('#')
        cubeLabel.equals(copiedLabel, ignoreCase = true) || terms.all { (label, term) ->
            val value = if (label) cubeLabel else cube.details.title
            value.contains(term, ignoreCase = true)
        }
    }
}

internal fun Cube.displayLabel(): String = "#${details.label.trimStart('#')}"
