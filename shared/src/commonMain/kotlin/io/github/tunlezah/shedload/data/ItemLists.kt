package io.github.tunlezah.shedload.data

/** Allowed values, copied from the AI guide. The spreadsheet has to match these letter for letter. */
val units = listOf("each", "pair", "set", "pack", "box", "roll", "bottle", "can", "tube", "bag", "length")

val categories = listOf(
    "Hand tools",
    "Power tools",
    "Tool accessories",
    "Fasteners",
    "Electrical",
    "Electronics and cables",
    "Plumbing",
    "Paint and adhesives",
    "Chemicals and fuels",
    "Garden",
    "Automotive",
    "Cleaning",
    "Safety gear",
    "Camping and outdoor",
    "Sports and toys",
    "Hobby and craft",
    "Household",
    "Documents",
    "Other",
)

const val LONGEST_NAME = 80

/** "2", "1 pair" or "3 boxes". */
fun amount(quantity: Int, unit: String): String = when {
    unit == "each" -> "$quantity"
    quantity == 1 -> "1 $unit"
    unit == "box" -> "$quantity boxes"
    else -> "$quantity ${unit}s"
}
