package dev.jason.gboardpatches.patches.gboard.features.describeedit

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import dev.jason.gboardpatches.patches.gboard.shared.isFieldReference
import dev.jason.gboardpatches.patches.gboard.shared.isOpcode
import dev.jason.gboardpatches.patches.gboard.shared.mutableClass
import dev.jason.gboardpatches.patches.shared.Constants.COMPATIBILITY_GBOARD

/** WritingToolsStylesAdapter (18.5.4). */
private const val STYLES_ADAPTER_CLASS = "Lhrh;"

/** JarvisPromptUtil: returns true only for a phone in landscape (enables the prompt flow). */
private const val PROMPT_UTIL_CLASS = "Lhny;"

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

        // Use the prompt-capable (landscape phone) Writing Tools flow everywhere, so tapping
        // "Describe your edit" opens the instruction box instead of running with no instruction.
        val promptUtil = mutableClass(PROMPT_UTIL_CLASS)
        val modeCheck = promptUtil.methods.single { method ->
            method.name == "b" && method.parameterTypes.isEmpty() && method.returnType == "Z"
        }
        val modeInstructions = modeCheck.implementation!!.instructions
        check(modeInstructions.isNotEmpty() && modeCheck.implementation!!.registerCount >= 1)
        modeCheck.replaceInstruction(0, "const/4 v0, 0x1")
        modeCheck.addInstruction(1, "return v0")
    }
}
