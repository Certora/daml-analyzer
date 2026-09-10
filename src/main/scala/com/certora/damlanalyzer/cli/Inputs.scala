package com.certora.damlanalyzer.cli

import java.io.File
import java.util.Locale
import scala.jdk.CollectionConverters._
import scala.util.Try

/** Each positional CLI argument can either be a .dar file or a directory of
  * .dar files. It is converted to a flat, ordered list of DARs to analyze. 
  */
object Inputs {

  def isDar(f: File): Boolean = f.isFile && f.getName.endsWith(".dar")

  def stem(f: File): String = f.getName.stripSuffix(".dar")

  /** Resolves `inputs` to the DARs to analyze, in command-line order.
   * Only works on direct .dar files in a directory, sorted by name.
   * Directories are not walked recursively.
   * This fails if a path is neither a `.dar` nor a
   * directory, or when no DARs are found at all.
   */
  def resolve(inputs: List[File]): Either[String, List[File]] =
    for {
      expanded <- sequence(inputs.map(expand)).map(_.flatten)
      unique   <- dedup(expanded)
      _        <- if (unique.isEmpty) Left(s"no .dar files found in: ${inputs.map(_.getPath).mkString(", ")}") else Right(())
    } yield unique

  /** Pair each DAR with the base name of its output files, i,e,. the DAR's 
    * name, unless another DAR has the same name (ignoring case, since macOS and
    * Windows treat Foo.json and foo.json as one file). It prepends enough parent
    * directories to tell them apart: c/same.dar and e/same.dar
    * become c_same and e_same.
    */
  def withOutputNames(dars: List[File]): Either[String, List[(File, String)]] = {
    val names = dars.groupBy(f => key(stem(f))).values.flatMap {
      case List(f) => List(f -> stem(f))
      case group   => disambiguate(group)
    }.toMap
    val named = dars.map(f => f -> names(f))
    noCollisions(named).map(_ => named)
  }

  private def key(name: String): String = name.toLowerCase(Locale.ROOT)

  private def disambiguate(group: List[File]): List[(File, String)] = {
    val dirs  = group.map(f => f -> parentDirs(f))
    val depth = dirs.map(_._2.size).max
    val k = (1 to depth)
      .find(k => dirs.map(d => key(d._2.takeRight(k).mkString("_"))).distinct.sizeIs == group.size)
      .getOrElse(depth)
    dirs.map { case (f, ds) => f -> (ds.takeRight(k) :+ stem(f)).mkString("_") }
  }

  /** Names of the directories above `f`, outermost first. */
  private def parentDirs(f: File): List[String] = {
    val real = Try(f.getCanonicalFile).getOrElse(f.getAbsoluteFile)
    Option(real.getParentFile).toList.flatMap(_.toPath.iterator().asScala.map(_.toString))
  }

  private def expand(in: File): Either[String, List[File]] =
    if (isDar(in)) {
      Right(List(in))
    }
    else if (in.isDirectory) {
      Option(in.listFiles())
        .map(_.toList.filter(isDar).sortBy(_.getName))
        .toRight(s"cannot read directory: ${in.getPath}")
    }
    else if (!in.exists()) {
      Left(s"no such file or directory: ${in.getPath}")
    }
    else {
      Left(s"not a .dar file or a directory: ${in.getPath}")
    }

  /** Drops files already seen by canonical path, keeps the first occurrence. */
  private def dedup(fs: List[File]): Either[String, List[File]] =
    sequence(fs.map(canonical)).map(_.distinctBy(_._1).map(_._2))

  private def canonical(f: File): Either[String, (String, File)] =
    Try(f.getCanonicalPath).toEither
      .map(_ -> f)
      .left.map(e => s"cannot resolve path ${f.getPath}: ${e.getMessage}")

  /** Last check on the final names. Only fails if two paths differ by case alone, or a prefixed name equals another DAR's own name. */
  private def noCollisions(named: List[(File, String)]): Either[String, Unit] = {
    val collisions = named.groupBy(n => key(n._2)).toList.filter(_._2.sizeIs > 1).sortBy(_._1)
    if (collisions.isEmpty) {
      Right(())
    }
    else {
      val lines = collisions.map { case (s, paths) => s"$s.dar: ${paths.map(_._1.getPath).mkString(", ")}" }
      Left(lines.mkString("output name collision; same DAR file name from different paths:\n  ", "\n  ", ""))
    }
  }

  private def sequence[A](xs: List[Either[String, A]]): Either[String, List[A]] =
    xs.partitionMap(identity) match {
      case (Nil, oks) => Right(oks)
      case (errs, _)  => Left(errs.mkString("\n"))
    }
}
