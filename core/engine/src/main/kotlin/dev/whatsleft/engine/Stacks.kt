package dev.whatsleft.engine

import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId

internal fun List<ItemStack>.plusStack(added: ItemStack): List<ItemStack> =
    if (any { it.item == added.item }) {
        map { if (it.item == added.item) it.copy(count = it.count + added.count) else it }
    } else {
        this + added
    }

internal fun List<ItemStack>.minusOne(item: ItemTypeId): List<ItemStack> =
    mapNotNull { if (it.item != item) it else if (it.count > 1) it.copy(count = it.count - 1) else null }

internal fun List<ItemStack>.minusStack(gone: ItemStack): List<ItemStack> =
    mapNotNull { if (it.item != gone.item) it else if (it.count > gone.count) it.copy(count = it.count - gone.count) else null }
