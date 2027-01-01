package dev.whatsleft.testing

import org.junit.jupiter.api.Assumptions

/** Whether this is the deep check (-Pdeep), which runs at night and before Dean plays. */
val isDeep: Boolean = System.getProperty("deep").toBoolean()

/** So many random games, fights or buildings in the deep check, and only the first few of the same ones in the everyday check. */
fun many(deep: Long, everyday: Long): Long = if (isDeep) deep else everyday

/** For a test that compares averages, which say nothing about a few games. In the everyday check it is skipped. */
fun onlyWhenDeep() = Assumptions.assumeTrue(isDeep, "Only in the deep check")
