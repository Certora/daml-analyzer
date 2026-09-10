package com.certora.damlanalyzer

import com.certora.damlanalyzer.cli.{CliConfig, Inputs, OutputFormat}
import org.scalatest.funsuite.AnyFunSuite
import java.io.File
import java.nio.file.Files

class InputsTests extends AnyFunSuite {

  private def tmpDir(): File = Files.createTempDirectory("daml-analyzer-inputs").toFile

  private def touch(dir: File, name: String): File = {
    val f = new File(dir, name)
    assert(f.createNewFile(), s"could not create $f")
    f
  }

  private def names(fs: List[File]): List[String] = fs.map(_.getName)

  test("a directory contributes its direct .dar children, sorted, without recursing") {
    val d = tmpDir()
    touch(d, "b-1.0.0.dar")
    touch(d, "a-1.0.0.dar")
    touch(d, "notes.txt")
    val sub = new File(d, "nested")
    assert(sub.mkdir())
    touch(sub, "c-1.0.0.dar")
    assert(Inputs.resolve(List(d)).map(names) == Right(List("a-1.0.0.dar", "b-1.0.0.dar")))
  }

  test("files and directories mix, in command-line order") {
    val d1 = tmpDir()
    val d2 = tmpDir()
    val x  = touch(d1, "x-1.0.0.dar")
    touch(d2, "z-1.0.0.dar")
    touch(d2, "y-1.0.0.dar")
    assert(Inputs.resolve(List(d2, x)).map(names) == Right(List("y-1.0.0.dar", "z-1.0.0.dar", "x-1.0.0.dar")))
  }

  test("the same DAR reached twice is analyzed once") {
    val d = tmpDir()
    val x = touch(d, "x-1.0.0.dar")
    assert(Inputs.resolve(List(x, d, x)).map(names) == Right(List("x-1.0.0.dar")))
  }

  test("a path that is neither a .dar nor a directory is an error") {
    val d   = tmpDir()
    val txt = touch(d, "readme.txt")
    assert(Inputs.resolve(List(txt)).swap.exists(_.contains("readme.txt")))
    assert(Inputs.resolve(List(new File(d, "does-not-exist.dar"))).isLeft)
  }

  test("every bad path is reported, not only the first") {
    val d = tmpDir()
    val msg = Inputs.resolve(List(new File(d, "one.txt"), new File(d, "two.txt"))).swap.getOrElse("")
    assert(msg.contains("one.txt") && msg.contains("two.txt"))
  }

  test("a directory that cannot be read is an error, even next to a valid input") {
    val ok       = tmpDir()
    val okDar    = touch(ok, "ok-1.0.0.dar")
    val locked   = tmpDir()
    touch(locked, "hidden-1.0.0.dar")
    assert(locked.setReadable(false))
    try {
      // Root (or a platform without POSIX permissions) can still list it; then this test proves nothing.
      assume(locked.listFiles() == null, "could not make the directory unreadable on this platform")
      val r = Inputs.resolve(List(okDar, locked))
      assert(r.swap.exists(m => m.contains("cannot read directory") && m.contains(locked.getName)))
    }
    finally {
      locked.setReadable(true)
    }
  }

  test("no DARs at all is an error") {
    assert(Inputs.resolve(List(tmpDir())).swap.exists(_.startsWith("no .dar files found")))
  }

  private def subDir(parent: File, name: String): File = {
    val d = new File(parent, name)
    assert(d.mkdirs(), s"could not create $d")
    d
  }

  private def outputNames(inputs: File*): Either[String, List[String]] =
    Inputs.resolve(inputs.toList).flatMap(Inputs.withOutputNames).map(_.map(_._2))

  test("DARs with distinct file names keep them as output names") {
    val root = tmpDir()
    val a    = touch(subDir(root, "a"), "x-1.0.0.dar")
    val b    = touch(subDir(root, "b"), "y-1.0.0.dar")
    assert(outputNames(a, b) == Right(List("x-1.0.0", "y-1.0.0")))
  }

  test("same-named DARs from different directories get their parent directory prepended") {
    val root = tmpDir()
    val c    = subDir(root, "c")
    val e    = subDir(root, "e")
    touch(c, "same-1.0.0.dar")
    touch(e, "same-1.0.0.dar")
    assert(outputNames(c, e) == Right(List("c_same-1.0.0", "e_same-1.0.0")))
  }

  test("as many parent directories are prepended as it takes to tell same-named DARs apart") {
    val root  = tmpDir()
    val token = touch(subDir(root, "token/.daml/dist"), "x-1.0.0.dar")
    val vault = touch(subDir(root, "vault/.daml/dist"), "x-1.0.0.dar")
    assert(outputNames(token, vault) == Right(List("token_.daml_dist_x-1.0.0", "vault_.daml_dist_x-1.0.0")))
  }

  test("a prepended name that equals another DAR's own name is an error, not an overwrite") {
    val root  = tmpDir()
    val c     = touch(subDir(root, "c"), "same.dar")
    val e     = touch(subDir(root, "e"), "same.dar")
    val clash = touch(subDir(root, "x"), "c_same.dar")
    assert(outputNames(c, e, clash).swap.exists(_.contains("collision")))
  }

  test("CLI accepts several positional inputs and treats them as batch mode") {
    val d = tmpDir()
    val a = touch(d, "a-1.0.0.dar")
    val b = touch(d, "b-1.0.0.dar")
    val c = CliConfig.parse(Array(a.getPath, b.getPath, "-o", new File(d, "out").getPath))
    assert(c.map(_.inputs.map(_.getName)).contains(List("a-1.0.0.dar", "b-1.0.0.dar")))
    assert(c.exists(_.isBatch))
  }

  test("CLI rejects several inputs without -o; a single DAR to stdout still works") {
    val d = tmpDir()
    val a = touch(d, "a-1.0.0.dar")
    val b = touch(d, "b-1.0.0.dar")
    assert(CliConfig.parse(Array(a.getPath, b.getPath, "-f", "json")).isEmpty)
    val single = CliConfig.parse(Array(a.getPath, "-f", "json"))
    assert(single.exists(c => !c.isBatch && c.format == OutputFormat.Json))
  }

  test("a missing path is reported as missing, not as a wrong file type") {
    val missing = new File(tmpDir(), "typo-1.0.0.dar")
    assert(Inputs.resolve(List(missing)).swap.exists(_.startsWith("no such file or directory")))
  }

  test("DAR file names that differ only in case are told apart too, since Foo.json and foo.json are one file on macOS and Windows") {
    val root = tmpDir()
    val a    = subDir(root, "a")
    val b    = subDir(root, "b")
    touch(a, "Token-1.0.0.dar")
    touch(b, "token-1.0.0.dar")
    assert(outputNames(a, b) == Right(List("a_Token-1.0.0", "b_token-1.0.0")))
  }
}
