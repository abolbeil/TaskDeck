package com.visualtasks.deck.domain

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.visualtasks.deck.R

/** Built-in vector icon presets. Persisted by [key]; unknown keys fall back to [GENERIC]. */
enum class IconPreset(val key: String, @param:DrawableRes val drawableRes: Int, @param:StringRes val labelRes: Int) {
    GAS("gas", R.drawable.ic_preset_gas, R.string.preset_gas),
    WATER_FILTER("water_filter", R.drawable.ic_preset_water_filter, R.string.preset_water_filter),
    ELECTRICITY("electricity", R.drawable.ic_preset_electricity, R.string.preset_electricity),
    WATER_BILL("water_bill", R.drawable.ic_preset_water_bill, R.string.preset_water_bill),
    RENT("rent", R.drawable.ic_preset_rent, R.string.preset_rent),
    GROCERIES("groceries", R.drawable.ic_preset_groceries, R.string.preset_groceries),
    VEHICLE("vehicle", R.drawable.ic_preset_vehicle, R.string.preset_vehicle),
    MEDICINE("medicine", R.drawable.ic_preset_medicine, R.string.preset_medicine),
    GENERIC("generic", R.drawable.ic_preset_generic, R.string.preset_generic);

    companion object {
        fun fromKey(key: String?): IconPreset = entries.firstOrNull { it.key == key } ?: GENERIC
    }
}
