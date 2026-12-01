package com.certora.damlanalyzer.schema

case class PackageRef(name: String, version: String, packageId: String)

case class AnalyzedPackage(
  name: String,
  version: String,
  packageId: String,
  lfVersion: String
)

// Line, column are optional.
// if we don't have ELocation for any reason,
// we just show the `file` from the caller's module.
// `pkg` is the package name the source file lives in.
// NOTE: for findings discovered by
// EVal-tracking into a dependency, this will differ from `caller.pkg`.
case class SourceLocation(
  pkg:         Option[String] = None,
  file:        String,
  startLine:   Option[Int] = None,
  startColumn: Option[Int] = None,
  endLine:     Option[Int] = None,
  endColumn:   Option[Int] = None
)

case class Caller(
  pkg:       String,
  version:   String,
  packageId: String,
  module:    String,
  template:  Option[String] = None,   // set when the caller is a template choice
  interface: Option[String] = None,   // set when the caller is an interface choice
  choice:    Option[String] = None,
  implements: Option[String] = None,  // set with `method`: the implemented interface, as Module.Name
  method:    Option[String] = None    // set when the caller is an interface instance method
)

case class Target(
  pkg:       String,
  version:   String,
  packageId: String,
  module:    String,
  template:  Option[String],
  interface: Option[String],
  choice:    Option[String],
  consuming: Option[Boolean]
)

case class CrossPackageInteraction(
  interactionType: InteractionType,
  source: Option[SourceLocation],
  caller: Caller,
  target: Target
)

case class Summary(
  totalInteractions: Int,
  byType: Map[String, Int],
  byTargetPackage: Map[String, Int]
)

case class AnalysisResult(
  analyzedPackage: AnalyzedPackage,
  dependencies: List[PackageRef],
  summary: Summary,
  interactions: List[CrossPackageInteraction]
)
