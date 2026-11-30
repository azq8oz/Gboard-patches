package dev.jason.gboardpatches.patches.gboard.features.describeedit

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import dev.jason.gboardpatches.patches.gboard.shared.isFieldReference
import dev.jason.gboardpatches.patches.gboard.shared.isOpcode
import dev.jason.gboardpatches.patches.gboard.shared.mutableClass
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

/** WritingToolsStylesAdapter (18.5.4). */
private const val STYLES_ADAPTER_CLASS = "Lhrh;"

/** Flag that hides the PROMPT ("Describe your edit") chip outside landscape phone mode. */
private const val PROMPT_CHIP_FLAG = "Lhrh;->v:Z"

@Suppress("unused")
val gboardDescribeYourEditPatch = bytecodePatch(
    name = "Always show Describe your edit",
    description = "Always show the \"Describe your edit\" chip in Writing Tools so you can " +
        "write your own instruction (sent to Google's writing tools server).",
    default = true,
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    execute {
        val owner = mutableClass(STYLES_ADAPTER_CLASS)
        val constructor = owner.methods.single { method ->
            method.name == "<init>" && method.parameterTypes.size == 8
        }
        val instructions = constructor.implementation!!.instructions
        val flagReadIndex = instructions.indexOfFirst { instruction ->
            instruction.isOpcode("IGET_BOOLEAN") && instruction.isFieldReference(PROMPT_CHIP_FLAG)
        }
        check(flagReadIndex >= 0) { "Could not find $PROMPT_CHIP_FLAG read in $STYLES_ADAPTER_CLASS" }
        val branchIndex = flagReadIndex + 1
        check(instructions[branchIndex].isOpcode("IF_EQZ")) {
            "Unexpected instruction after $PROMPT_CHIP_FLAG: ${instructions[branchIndex].opcode}"
        }
        constructor.replaceInstruction(branchIndex, "nop")
    }
}
