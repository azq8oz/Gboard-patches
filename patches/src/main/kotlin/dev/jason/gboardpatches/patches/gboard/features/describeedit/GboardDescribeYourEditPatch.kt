package dev.jason.gboardpatches.patches.gboard.features.describeedit

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.util.smali.ExternalLabel
import dev.jason.gboardpatches.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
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

/** Writing Tools panel controller (implements the styles adapter callback). */
private const val PANEL_CLASS = "Lhqo;"

private val DESCRIBE_EDIT_INJECTION = """
    sget-object v6, Lotc;->a:Lotc;
    if-ne v5, v6, :morphe_ai_style_skip
    invoke-static {}, Ldev/jason/gboardpatches/extension/aistyles/GboardAiStylesGoogleBridge;->activeInstruction()Ljava/lang/String;
    move-result-object v6
    if-eqz v6, :morphe_ai_style_skip
    iget-object v7, v1, Lhqo;->o:Lqyu;
    if-eqz v7, :morphe_ai_style_skip
    invoke-static {v7}, Lqyu;->v(Lqyu;)Lqys;
    move-result-object v7
    invoke-static {v6}, Lj${'$'}/util/Optional;->of(Ljava/lang/Object;)Lj${'$'}/util/Optional;
    move-result-object v6
    invoke-virtual {v7, v6}, Lqys;->h(Lj${'$'}/util/Optional;)V
    sget-object v6, Lxif;->t:Lxif;
    iput-object v6, v7, Lqys;->a:Ljava/lang/Object;
    invoke-virtual {v7}, Lqys;->a()Lqyu;
    move-result-object v7
    iput-object v7, v1, Lhqo;->o:Lqyu;
    const/4 v6, 0x1
    goto :morphe_ai_style_continue
    :morphe_ai_style_skip
    nop
""".trimIndent()

/** Writing Tools V1.5 panel controller, the one used on foldables/tablets. */
private const val COMPACT_PANEL_CLASS = "Lhpz;"

private val COMPACT_PANEL_INJECTION = """
    invoke-virtual {p0}, Lhpz;->b()Lotc;
    move-result-object v0
    sget-object v1, Lotc;->a:Lotc;
    if-ne v0, v1, :morphe_ai_style_compact_skip
    invoke-static {}, Ldev/jason/gboardpatches/extension/aistyles/GboardAiStylesGoogleBridge;->activeInstruction()Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :morphe_ai_style_compact_skip
    iget-object v1, p0, Lhpz;->t:Lqyu;
    if-eqz v1, :morphe_ai_style_compact_skip
    invoke-static {v1}, Lqyu;->v(Lqyu;)Lqys;
    move-result-object v1
    invoke-static {v0}, Lj${'$'}/util/Optional;->of(Ljava/lang/Object;)Lj${'$'}/util/Optional;
    move-result-object v0
    invoke-virtual {v1, v0}, Lqys;->h(Lj${'$'}/util/Optional;)V
    sget-object v0, Lxif;->t:Lxif;
    iput-object v0, v1, Lqys;->a:Ljava/lang/Object;
    invoke-virtual {v1}, Lqys;->a()Lqyu;
    move-result-object v1
    iput-object v1, p0, Lhpz;->t:Lqyu;
    :morphe_ai_style_compact_skip
    nop
""".trimIndent()

/** Writing Tools request dispatcher: z(style, trigger, callback). */
private const val DISPATCHER_CLASS = "Lhnk;"

/** Send "Describe your edit" as Google's My Style request (instruction comes from the flag hook). */
private val DISPATCHER_INJECTION = """
    sget-object v0, Lotc;->a:Lotc;
    move-object/from16 v1, p1
    if-ne v1, v0, :morphe_ai_style_dispatch_skip
    invoke-static {}, Ldev/jason/gboardpatches/extension/aistyles/GboardAiStylesGoogleBridge;->activeInstructionQuiet()Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :morphe_ai_style_dispatch_skip
    sget-object v0, Lotc;->c:Lotc;
    move-object/from16 p1, v0
    :morphe_ai_style_dispatch_skip
    nop
""".trimIndent()

@Suppress("unused")
val gboardDescribeYourEditPatch = bytecodePatch(
    name = "Always show Describe your edit",
    description = "Always show the \"Describe your edit\" chip in Writing Tools so you can " +
        "write your own instruction (sent to Google's writing tools server).",
    default = true,
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)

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

        // When "Describe your edit" is tapped, attach the user's chosen style instruction
        // (AI Styles settings) to the request that goes to Google's writing tools server.
        val panel = mutableClass(PANEL_CLASS)
        val onStyle = panel.methods.single { method ->
            method.name == "B" && method.parameterTypes.map { it.toString() } == listOf("Lotc;") &&
                method.returnType == "Z"
        }
        val panelInstructions = onStyle.implementation!!.instructions
        val promptCheckIndex = panelInstructions.indexOfFirst { instruction ->
            instruction.isOpcode("SGET_OBJECT") && instruction.isFieldReference("Lotc;->a:Lotc;")
        }
        check(promptCheckIndex > 0) { "PROMPT check not found in $PANEL_CLASS.B" }
        check(panelInstructions[promptCheckIndex + 1].isOpcode("IF_NE"))
        val continueIndex = panelInstructions.indexOfFirst { instruction ->
            instruction.isOpcode("IGET_OBJECT") && instruction.isFieldReference("Lhqo;->V:Lxqp;")
        }
        check(continueIndex > promptCheckIndex) { "Request continuation not found in $PANEL_CLASS.B" }
        onStyle.addInstructionsWithLabels(
            promptCheckIndex,
            DESCRIBE_EDIT_INJECTION,
            ExternalLabel("morphe_ai_style_continue", panelInstructions[continueIndex]),
        )

        // Same for the compact panel controller (used on this device).
        val compactPanel = mutableClass(COMPACT_PANEL_CLASS)
        val runStyle = compactPanel.methods.single { method ->
            method.name == "p" && method.parameterTypes.isEmpty() && method.returnType == "Z"
        }
        check(runStyle.implementation!!.registerCount >= 3)
        runStyle.addInstructionsWithLabels(0, COMPACT_PANEL_INJECTION)

        val dispatcher = mutableClass(DISPATCHER_CLASS)
        val dispatch = dispatcher.methods.single { method ->
            method.name == "z" &&
                method.parameterTypes.map { it.toString() } == listOf("Lotc;", "Lqyu;", "Loqm;")
        }
        check(dispatch.implementation!!.registerCount >= 4)
        dispatch.addInstructionsWithLabels(0, DISPATCHER_INJECTION)
    }
}
