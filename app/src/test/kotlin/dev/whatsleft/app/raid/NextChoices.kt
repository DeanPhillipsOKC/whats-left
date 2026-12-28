package dev.whatsleft.app.raid

/** Every button between two buildings. */
internal val NextView.choices get() = lessons.map { it.choice } + places.map { it.choice } + listOfNotNull(sleep?.choice)
