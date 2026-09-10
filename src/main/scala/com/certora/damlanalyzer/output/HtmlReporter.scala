package com.certora.damlanalyzer.output

import com.certora.damlanalyzer.schema.AnalysisResult
import java.io.File
import scala.io.Source

object HtmlReporter {

  private lazy val template: String = {
    val src = Source.fromResource("viewer/index.html")
    try src.mkString
    finally src.close()
  }

  /** Each result comes with the DAR it was read from. When two results have the same
    * package name and version, the viewer would show two identical sections, so those
    * results also carry the DAR's path, as given on the command line.
    */
  def render(results: Seq[(AnalysisResult, File)]): String = {
    val dupes    = results.groupBy { case (r, _) => pkgKey(r) }.filter(_._2.sizeIs > 1).keySet
    val labeled  = results.map { case (r, dar) => r -> Option.when(dupes(pkgKey(r)))(dar.getPath) }
    val safeJson = JsonReporter.renderArrayCompact(labeled).replace("<", "\\u003c")
    val inject   = s"""<script>window.EMBEDDED_RESULTS=$safeJson;</script>"""
    val idx      = template.indexOf("<script>")
    require(idx >= 0, "viewer template missing <script> tag")
    template.substring(0, idx) + inject + "\n" + template.substring(idx)
  }

  private def pkgKey(r: AnalysisResult): (String, String) = (r.analyzedPackage.name, r.analyzedPackage.version)
}
