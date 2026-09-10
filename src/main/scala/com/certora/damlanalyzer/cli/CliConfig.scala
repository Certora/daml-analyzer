package com.certora.damlanalyzer.cli

import com.certora.damlanalyzer.BuildInfo
import com.certora.damlanalyzer.cli.OutputFormat.All
import scopt.OParser
import java.io.File

case class CliConfig(
    inputs: List[File] = Nil,
    format: OutputFormat = All, // default when -o is set: json + dot + html
    outputDir: Option[File] = None
) {
  /** `-o` is required. */
  def isBatch: Boolean = inputs.sizeIs > 1 || inputs.exists(_.isDirectory)
}

object CliConfig {
  private val builder = OParser.builder[CliConfig]

  private val stdoutHint    = OutputFormat.singles.map(f => s"-f ${f.name}").mkString(", ")
  private val singlesJoined = OutputFormat.singles.map(_.name).mkString("+")
  private val singlesQuoted = OutputFormat.quoteJoined(OutputFormat.singles)

  val parser: OParser[_, CliConfig] = {
    import builder._

    OParser.sequence(
      programName(BuildInfo.name),
      head(BuildInfo.name, BuildInfo.version),

      arg[File]("<dar-or-dir>...")
        .unbounded()
        .required()
        .action((f, c) => c.copy(inputs = c.inputs :+ f))
        .text("One or more paths, each a .dar file or a directory of .dar files (directories are not searched recursively)"),

      opt[OutputFormat]('f', "format")
        .valueName(OutputFormat.displayList)
        .action((s, c) => c.copy(format = s))
        .text(s"Output format: '${All.name}' ($singlesJoined, default when -o is set), $singlesQuoted. Stdout only allows one of $singlesQuoted."),

      opt[File]('o', "output")
        .valueName("<dir>")
        .action((f, c) => c.copy(outputDir = Some(f)))
        .text("Output directory. Required when analyzing more than one DAR or a directory."),

      help('h', "help").text("Print this message"),

      checkConfig { c =>
        if (c.isBatch && c.outputDir.isEmpty) {
          Left("batch mode (more than one input, or a directory) requires -o <dir>")
        } else if (c.outputDir.isEmpty && c.format == All) {
          Left(s"stdout dump must be run with $stdoutHint")
        } else {
          Right(())
        }
      }
    )
  }

  def parse(args: Array[String]): Option[CliConfig] =
    OParser.parse(parser, args, CliConfig())
}
