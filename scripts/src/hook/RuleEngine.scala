/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package pgjdbcdev
package hook

import hook.BashParser.BashExpr

/** Rule evaluation engine for bash commands.
  *
  * Only two things are blocked: `sbt` (use `sbtn`) and recursive/forced `rm`.
  * Everything else is allowed.
  */
object RuleEngine {

  enum Decision {
    case Allow
    case Deny(reason: String)
    case Pass(suggestion: String)
  }

  def evaluateCommand(cmd: BashExpr.Simple): Decision = {
    val program = normalizeProgramName(cmd.program)
    program match {
      case "sbt" =>
        Decision.Deny("Use 'sbtn' instead of 'sbt' for faster iteration (see CLAUDE.md)")
      case "rm" if cmd.args.exists(a => a.startsWith("-") && !a.startsWith("--") && (a.contains("r") || a.contains("R") || a.contains("f"))) ||
                   cmd.args.exists(a => a == "--recursive" || a == "--force") =>
        Decision.Deny(s"Destructive: rm ${cmd.args.mkString(" ")}")
      case _ => Decision.Allow
    }
  }

  private def normalizeProgramName(program: String): String =
    if (program.contains("/")) program.split("/").last else program

  def evaluate(expr: BashExpr): Decision = {
    val denies = BashParser.allCommands(expr).map(evaluateCommand).collect { case d: Decision.Deny => d }
    denies.lastOption.getOrElse(Decision.Allow)
  }
}
