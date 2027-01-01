package com.cahangir.asistan.core

/** Sentences the user made up ("evə gedirəm") and what they stand for. */
data class Phrase(val said: String, val steps: List<String>)

object Phrases {
    private fun key(s: String) = Az.words(s).map(Az::fold).filter { it !in setOf("men", "hey", "cahangir") }.joinToString(" ")
    fun find(said: String, all: List<Phrase>): Phrase? { val k = key(said); return all.firstOrNull { key(it.said) == k } ?: all.firstOrNull { k.length >= 8 && Az.near(key(it.said).replace(" ", ""), k.replace(" ", "")) } }

    /** Steps that take the screen away come last, and only one can. */
    fun order(c: List<Command>): List<Command> = c.filter { !leaves(it) } + c.filter(::leaves)
    fun leaves(c: Command) = c is Command.Open || c is Command.Call || (c is Command.Message && c.at == null)
}
