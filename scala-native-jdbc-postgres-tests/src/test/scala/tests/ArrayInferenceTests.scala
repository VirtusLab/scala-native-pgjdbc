/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import java.sql.{Connection, PreparedStatement, SQLException, Types}
import java.util.Properties

import scala.collection.mutable.ListBuffer

/** Regression suite for binding Java arrays when the platform erases reference-array element types
  * (Scala Native), built from docs/ARRAYS.md sections 5 and 7. Not a pgjdbc port.
  *
  * Every case runs on both platforms. On the JVM it runs against real pgjdbc 42.7.10 and the
  * expectations are the measured ones (docs/arrays/jvm-array-probe.txt, parts A, B and D). On Scala
  * Native the expectations are those of the design in docs/ARRAYS.md section 6:
  *   - an array whose non-null elements share a class binds exactly as pgjdbc binds the array declared
  *     with that class (same outcome in every SQL context);
  *   - an array with no non-null element (empty, all-null, zero-element nested) binds as an untyped
  *     literal: 12 of the 16 contexts work, the 4 polymorphic functions fail (as in pgjdbc's simple mode);
  *   - an array whose elements share no mapped class (mixed, Integer and Long) fails with 07006.
  */
class ArrayInferenceTests extends munit.FunSuite:
  import ArrayInferenceTests.*

  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  private def modeFixture(mode: Mode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(mode.props)
      TestUtil.createTempTable(c, "arrprobe", "int_arr int4[], text_arr text[], date_arr date[]")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "arrprobe")
      c.close()
  )

  /** "ok", or the SQLState of the SQLException thrown by binding or executing. */
  private def outcome(con: Connection, sql: String, bind: PreparedStatement => Unit): String =
    val ps = con.prepareStatement(sql)
    try
      bind(ps)
      if ps.execute() then
        val rs = ps.getResultSet()
        try
          if rs.next() then rs.getObject(1)
        finally rs.close()
      "ok"
    catch case e: SQLException => String.valueOf(e.getSQLState)
    finally ps.close()

  private def row(con: Connection, arr: AnyRef): String =
    Contexts.map((_, sql) => outcome(con, sql, _.setObject(1, arr))).mkString(" ")

  private def describe(results: String): String =
    Contexts.map(_._1).zip(results.split(' ')).map((c, r) => s"$c=$r").mkString(", ")

  // --- setObject(i, arr) in the 16 SQL contexts (docs/ARRAYS.md 5.2) ---

  for mode <- Mode.values do
    for c <- NoInfoCases ++ TypedCases do
      modeFixture(mode).test(s"setObject ${c.label} ($mode)") { con =>
        val expected = c.expected(mode)
        val actual = row(con, c.make())
        assertEquals(actual, expected, s"per context: ${describe(actual)}")
      }

    // The design's headline numbers: on Native, every array without element information works in
    // exactly 12 contexts, the same 12 as pgjdbc's simple mode.
    modeFixture(mode).test(s"empty and all-null arrays work in exactly 12 contexts on Scala Native ($mode)") { con =>
      assume(TestUtil.referenceArrayTypesErased, "pgjdbc on the JVM types these arrays from their declared class")
      for c <- NoInfoCases do
        val actual = row(con, c.make())
        assertEquals(actual.split(' ').count(_ == "ok"), 12, s"${c.label}: ${describe(actual)}")
        assertEquals(actual, Untyped, s"${c.label}: ${describe(actual)}")
    }

  // --- createArrayOf(type, arr) with empty, all-null and nested arrays (docs/ARRAYS.md 5.1) ---

  for mode <- Mode.values do
    modeFixture(mode).test(s"createArrayOf with empty and all-null arrays, 14 types ($mode)") { con =>
      val failures = ListBuffer.empty[String]
      for t <- ElementTypes; (label, make, ndims, cardinality) <- EmptyAndNullShapes do
        val r =
          try
            val ps = con.prepareStatement(s"select array_ndims(x), cardinality(x) from (select ?::$t[] as x) s")
            try
              ps.setArray(1, con.createArrayOf(t, make()))
              val rs = ps.executeQuery()
              assert(rs.next())
              val nd = rs.getObject(1)
              val card = rs.getInt(2)
              rs.close()
              if String.valueOf(nd) == String.valueOf(ndims) && card == cardinality then "ok"
              else s"ndims=$nd cardinality=$card"
            finally ps.close()
          catch case e: SQLException => s"ERR ${e.getSQLState} ${e.getMessage}"
        if r != "ok" then failures += s"$t $label: $r"
      assertEquals(failures.toList, Nil)
    }

    modeFixture(mode).test(s"createArrayOf with zero-element nested arrays T[1][0], 14 types ($mode)") { con =>
      val failures = ListBuffer.empty[String]
      for t <- ElementTypes; (label, make) <- ZeroElementNestedShapes do
        val r =
          try
            val ps = con.prepareStatement(s"select cardinality(x) from (select ?::$t[] as x) s")
            try
              ps.setArray(1, con.createArrayOf(t, make()))
              val rs = ps.executeQuery()
              assert(rs.next())
              val card = rs.getInt(1)
              rs.close()
              if card == 0 then "ok" else s"cardinality=$card"
            finally ps.close()
          catch case e: SQLException => String.valueOf(e.getSQLState)
        // Scala Native sends zero-element arrays as '{}' (docs/ARRAYS.md 6.5), so every type works.
        // pgjdbc sends '{{}}', which PostgreSQL rejects (22P02), except through its typed binary encoders.
        val expected =
          if TestUtil.referenceArrayTypesErased then "ok"
          else if mode == Mode.Extended && JvmZeroElementNestedOk((t, label)) then "ok"
          else "22P02"
        if r != expected then failures += s"$t $label: expected $expected, got $r"
      assertEquals(failures.toList, Nil)
    }

  // --- Values, not just outcomes ---

  modeFixture(Mode.Extended).test("bare select ? of an empty String[]") { con =>
    val ps = con.prepareStatement("select ?")
    ps.setObject(1, new Array[String](0))
    val rs = ps.executeQuery()
    assert(rs.next())
    val v = rs.getObject(1)
    if TestUtil.referenceArrayTypesErased then
      // Scala Native: no element information, so the array goes out as an untyped literal and, with
      // no context to type it, comes back as text (docs/ARRAYS.md 5.2, "Non-error difference in C8").
      assertEquals(v, "{}": Object)
    else
      assert(v.isInstanceOf[java.sql.Array], s"pgjdbc sends String[] as varchar[]: $v")
      assertEquals(v.asInstanceOf[java.sql.Array].getBaseTypeName(), "varchar")
    rs.close()
    ps.close()
  }

  for mode <- Mode.values do
    modeFixture(mode).test(s"Object[] of Strings binds like String[] ($mode)") { con =>
      val ps = con.prepareStatement("insert into arrprobe(text_arr) values (?)")
      val objects: Array[Object] = Array("a", "b")
      if TestUtil.referenceArrayTypesErased then
        ps.setObject(1, objects)
        assertEquals(ps.executeUpdate(), 1)
        val rs = con.createStatement().executeQuery("select text_arr from arrprobe")
        assert(rs.next())
        assertEquals(rs.getArray(1).getArray().asInstanceOf[Array[String]].toSeq, Seq("a", "b"))
        rs.close()
      else
        val e = intercept[SQLException](ps.setObject(1, objects))
        assertEquals(e.getSQLState, "07006")
      ps.close()
    }

    modeFixture(mode).test(s"Number[] of Integers binds like Integer[] ($mode)") { con =>
      val ps = con.prepareStatement("insert into arrprobe(int_arr) values (?)")
      val numbers: Array[Number] = Array(Integer.valueOf(1), Integer.valueOf(2))
      if TestUtil.referenceArrayTypesErased then
        ps.setObject(1, numbers)
        assertEquals(ps.executeUpdate(), 1)
        val rs = con.createStatement().executeQuery("select int_arr from arrprobe")
        assert(rs.next())
        val ints = rs.getArray(1).getArray().asInstanceOf[Array[Integer]]
        // Object.equals per element, so a wrong boxed type (e.g. Long) fails
        assert(
          java.util.Arrays.equals(ints.asInstanceOf[Array[Object]], Array[Object](Integer.valueOf(1), Integer.valueOf(2))),
          java.util.Arrays.toString(ints.asInstanceOf[Array[Object]])
        )
        rs.close()
      else
        val e = intercept[SQLException](ps.setObject(1, numbers))
        assertEquals(e.getSQLState, "07006")
      ps.close()
    }

    modeFixture(mode).test(s"Integer and Long together give 07006 ($mode)") { con =>
      val ps = con.prepareStatement("insert into arrprobe(int_arr) values (?)")
      val mixed: Array[Number] = Array(Integer.valueOf(1), java.lang.Long.valueOf(2L))
      val e = intercept[SQLException](ps.setObject(1, mixed))
      assertEquals(e.getSQLState, "07006")
      ps.close()
    }

    modeFixture(mode).test(s"mixed Object[] gives 07006 ($mode)") { con =>
      val ps = con.prepareStatement("insert into arrprobe(text_arr) values (?)")
      val mixed: Array[Object] = Array("a", Integer.valueOf(1))
      val e1 = intercept[SQLException](ps.setObject(1, mixed))
      assertEquals(e1.getSQLState, "07006")
      val e2 = intercept[SQLException](ps.setObject(1, mixed, Types.ARRAY))
      assertEquals(e2.getSQLState, "07006")
      ps.close()
    }

    // docs/ARRAYS.md 6.2: a reference array already being scanned contributes Object, so a
    // self-referencing Object[] is rejected like on the JVM instead of overflowing the stack.
    modeFixture(mode).test(s"self-referencing Object[] gives 07006 ($mode)") { con =>
      val ps = con.prepareStatement("insert into arrprobe(text_arr) values (?)")
      val cyclic = new Array[Object](2)
      cyclic(0) = "a"
      cyclic(1) = cyclic
      val e1 = intercept[SQLException](ps.setObject(1, cyclic))
      assertEquals(e1.getSQLState, "07006")
      val e2 = intercept[SQLException](ps.setObject(1, cyclic, Types.ARRAY))
      assertEquals(e2.getSQLState, "07006")
      ps.close()
    }

    // --- Binary encoders: byte[][] and 2-D int arrays ---

    modeFixture(mode).test(s"byte[][] via setObject ($mode)") { con =>
      val in: Array[Array[Byte]] = Array(Array[Byte](1, 0xff.toByte), null, Array[Byte]())
      val ps = con.prepareStatement("select ?::bytea[]")
      ps.setObject(1, in)
      val rs = ps.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      assertEquals(arr.getBaseTypeName(), "bytea")
      assertBytea(arr.getArray(), in)
      rs.close()
      ps.close()
    }

    modeFixture(mode).test(s"byte[][] via createArrayOf(bytea) ($mode)") { con =>
      val in: Array[Array[Byte]] = Array(Array[Byte](1, 0xff.toByte), null, Array[Byte]())
      val created = con.createArrayOf("bytea", in.asInstanceOf[Array[Object]])
      assertBytea(created.getArray(), in)
      val ps = con.prepareStatement("select ?::bytea[]")
      ps.setArray(1, created)
      val rs = ps.executeQuery()
      assert(rs.next())
      assertBytea(rs.getArray(1).getArray(), in)
      rs.close()
      ps.close()
    }

    modeFixture(mode).test(s"int[][] and Integer[][] via setObject ($mode)") { con =>
      val ints: Array[Array[Int]] = Array(Array(1, 2), Array(3, 4))
      val integers: Array[Array[Integer]] = Array(Array[Integer](1, 2), Array[Integer](3, null))
      for (label, arr, expected) <- List(
          ("int[][]", ints: AnyRef, "{{1,2},{3,4}}"),
          ("Integer[][]", integers: AnyRef, "{{1,2},{3,NULL}}")
        )
      do
        val ps = con.prepareStatement("select ?::int4[]::text")
        ps.setObject(1, arr)
        val rs = ps.executeQuery()
        assert(rs.next())
        assertEquals(rs.getString(1), expected, label)
        rs.close()
        ps.close()
    }

  test("PgArray.toString() of a binary bytea[]") {
    // prepareThreshold=-1 makes the result binary (bytea[] is a default binary type), so toString()
    // re-encodes the decoded byte[][] through ArrayEncoding.
    val props = new Properties()
    props.setProperty("prepareThreshold", "-1")
    val con = TestUtil.openDB(props)
    try
      val ps = con.prepareStatement("select '{\"\\\\x01ff\",NULL}'::bytea[]")
      val rs = ps.executeQuery()
      assert(rs.next())
      val arr = rs.getArray(1)
      assertEquals(arr.toString(), "{\"\\\\x01ff\",NULL}")
      rs.close()
      ps.close()
    finally con.close()
  }

  // --- Statement reuse across the server-prepare threshold ---

  for mode <- Mode.values do
    test(s"statement reuse alternating typed and untyped arrays across prepareThreshold ($mode)") {
      val con = TestUtil.openDB(mode.props)
      try
        TestUtil.createTempTable(con, "arrreuse", "id serial primary key, int_arr int4[]")
        val values: List[(AnyRef, Int)] = List(
          (Array[Integer](1, 2), 2),
          (new Array[Integer](0), 0),
          (Array[Integer](null, null), 2),
          (Array[Int](7), 1)
        )
        val ps = con.prepareStatement("insert into arrreuse(int_arr) values (?)")
        val counts = for i <- 0 until 12 yield
          ps.setObject(1, values(i % values.size)._1)
          ps.executeUpdate()
        ps.close()
        assertEquals(counts.mkString, "111111111111")

        val rs = con.createStatement().executeQuery("select coalesce(cardinality(int_arr), -1) from arrreuse order by id")
        val cards = ListBuffer.empty[Int]
        while rs.next() do cards += rs.getInt(1)
        rs.close()
        assertEquals(cards.toList, List.tabulate(12)(i => values(i % values.size)._2))
        TestUtil.dropTable(con, "arrreuse")
      finally con.close()
    }

  private def assertBytea(decoded: AnyRef, expected: Array[Array[Byte]]): Unit =
    val actual = decoded.asInstanceOf[Array[Array[Byte]]]
    assertEquals(actual.length, expected.length)
    for i <- expected.indices do
      assert(
        java.util.Arrays.equals(actual(i), expected(i)),
        s"element $i: ${java.util.Arrays.toString(actual(i))} != ${java.util.Arrays.toString(expected(i))}"
      )

object ArrayInferenceTests:

  enum Mode:
    case Extended, Simple

    def props: Properties =
      val p = new Properties()
      if this == Simple then p.setProperty("preferQueryMode", "simple")
      p

  /** C1-C16 of docs/ARRAYS.md 5.2. */
  val Contexts: List[(String, String)] = List(
    "C1" -> "insert into arrprobe(int_arr) values (?)",
    "C2" -> "insert into arrprobe(text_arr) values (?)",
    "C3" -> "insert into arrprobe(date_arr) values (?)",
    "C4" -> "update arrprobe set int_arr = ? where false",
    "C5" -> "select count(*) from arrprobe where int_arr = ?",
    "C6" -> "select 1 = any(?)",
    "C7" -> "select 'a' = any(?)",
    "C8" -> "select ?",
    "C9" -> "select cardinality(?)",
    "C10" -> "select array_length(?, 1)",
    "C11" -> "select ?::int[]",
    "C12" -> "select count(*) from unnest(?)",
    "C13" -> "select '{1}'::int[] || ?",
    "C14" -> "select '{1}'::int[] @> ?",
    "C15" -> "select coalesce(null::int[], ?)",
    "C16" -> "select array_to_string(?, ',')"
  )

  // Outcome rows, C1..C16: "ok" or the SQLState. Measured in docs/arrays/jvm-array-probe.txt (part B).

  /** Untyped literal: pgjdbc's simple mode for any array, Scala Native for arrays without elements. */
  val Untyped = "ok ok ok ok ok ok ok ok 42804 42804 ok 42725 ok ok ok 42804"
  /** setObject with an array pgjdbc cannot type (Object[], Number[], mixed). */
  val Rejected: String = List.fill(16)("07006").mkString(" ")

  val StringExt = "42804 ok 42804 42804 42883 42883 ok ok ok ok ok ok 42883 42883 42846 ok"
  val IntegerExt = "ok ok 42804 ok ok ok 22P02 ok ok ok ok ok ok ok ok ok"
  val NestedZeroSimple = "22P02 22P02 22P02 22P02 22P02 22P02 22P02 ok 42804 42804 22P02 42725 22P02 22P02 22P02 42804"

  val StringsExt = "42804 ok 42804 42804 42883 42883 ok ok ok ok 22P02 ok 42883 42883 42846 ok"
  val StringsSimple = "22P02 ok 22007 22P02 22P02 22P02 ok ok 42804 42804 22P02 42725 22P02 22P02 22P02 42804"
  val IntegersExt = "ok ok 42804 ok ok ok 22P02 ok ok ok ok ok ok ok ok ok"
  val IntegersSimple = "ok ok 22007 ok ok ok ok ok 42804 42804 ok 42725 ok ok ok 42804"
  val Ints2dExt = "ok ok 42804 ok ok ok 22P02 ok ok ok ok ok 2202E ok ok ok"
  val Ints2dSimple = "ok ok 22007 ok ok ok ok ok 42804 42804 ok 42725 2202E ok ok 42804"
  val ByteaExt = "42804 ok 42804 42804 42883 42883 ok ok ok ok 42846 ok 42883 42883 42846 ok"
  val ByteaSimple = StringsSimple
  val LongExt = "ok ok 42804 ok 42883 ok 22P02 ok ok ok ok ok ok 42883 ok ok"
  val LongSimple = IntegersSimple
  val DoubleExt = LongExt
  val DoubleSimple = StringsSimple
  val BigDecimalExt = LongExt
  val BigDecimalSimple = StringsSimple
  val BooleanExt = "42804 ok 42804 42804 42883 42883 22P02 ok ok ok ok ok 42883 42883 42846 ok"
  val BooleanSimple = IntegersSimple
  val DateExt = "42804 ok ok 42804 42883 42883 22007 ok ok ok 42846 ok 42883 42883 42846 ok"
  val DateSimple = "22P02 ok ok 22P02 22P02 22P02 ok ok 42804 42804 22P02 42725 22P02 22P02 22P02 42804"
  val TimestampExt = DateExt
  val TimestampSimple = DateSimple
  val UuidExt = "42804 ok 42804 42804 42883 42883 22P02 ok ok ok 42846 ok 42883 42883 42846 ok"
  val UuidSimple = StringsSimple

  final case class Case(
      label: String,
      make: () => AnyRef,
      jvmExtended: String,
      jvmSimple: String,
      nativeExtended: String,
      nativeSimple: String
  ):
    def expected(mode: Mode): String =
      (TestUtil.referenceArrayTypesErased, mode) match
        case (false, Mode.Extended) => jvmExtended
        case (false, Mode.Simple) => jvmSimple
        case (true, Mode.Extended) => nativeExtended
        case (true, Mode.Simple) => nativeSimple

  /** No non-null element: pgjdbc types them from the declared class; Scala Native sends an untyped
    * literal ('{}' when there are no elements at all), docs/ARRAYS.md 6.5.
    */
  private def noInfo(label: String, make: () => AnyRef, jvmExtended: String, jvmSimple: String): Case =
    Case(label, make, jvmExtended, jvmSimple, Untyped, Untyped)

  val NoInfoCases: List[Case] = List(
    noInfo("Object[]{}", () => new Array[Object](0), Rejected, Rejected),
    noInfo("String[]{}", () => new Array[String](0), StringExt, Untyped),
    noInfo("Integer[]{}", () => new Array[Integer](0), IntegerExt, Untyped),
    noInfo("Object[]{null}", () => new Array[Object](1), Rejected, Rejected),
    noInfo("String[]{null}", () => new Array[String](1), StringExt, Untyped),
    noInfo("Integer[]{null}", () => new Array[Integer](1), IntegerExt, Untyped),
    noInfo("Object[]{null,null}", () => new Array[Object](2), Rejected, Rejected),
    noInfo("String[]{null,null}", () => new Array[String](2), StringExt, Untyped),
    noInfo("Integer[]{null,null}", () => new Array[Integer](2), IntegerExt, Untyped),
    noInfo("String[1][0]", () => Array.ofDim[String](1, 0), StringExt, NestedZeroSimple),
    noInfo("Integer[1][0]", () => Array.ofDim[Integer](1, 0), IntegerExt, NestedZeroSimple),
    noInfo("Object[1][0]", () => Array.ofDim[Object](1, 0), Rejected, Rejected),
    noInfo("String[1][1]{{null}}", () => Array.ofDim[String](1, 1), StringExt, Untyped),
    noInfo("Integer[1][1]{{null}}", () => Array.ofDim[Integer](1, 1), IntegerExt, Untyped)
  )

  /** Same on both platforms: the elements share the declared class (docs/ARRAYS.md 6.7). */
  private def same(label: String, make: () => AnyRef, ext: String, simple: String): Case =
    Case(label, make, ext, simple, ext, simple)

  /** Declared wider than the elements: pgjdbc rejects them, Scala Native binds them as the array of
    * the elements' class, which is all it can see (docs/ARRAYS.md 6.3).
    */
  private def inferred(label: String, make: () => AnyRef, ext: String, simple: String): Case =
    Case(label, make, Rejected, Rejected, ext, simple)

  private def ts = java.sql.Timestamp.valueOf("2024-01-02 03:04:05")

  val TypedCases: List[Case] = List(
    same("String[]{a,b}", () => Array[String]("a", "b"), StringsExt, StringsSimple),
    same("String[]{a,null}", () => Array[String]("a", null), StringsExt, StringsSimple),
    same("Integer[]{1,2}", () => Array[Integer](1, 2), IntegersExt, IntegersSimple),
    same("int[]{1,2}", () => Array[Int](1, 2), IntegersExt, IntegersSimple),
    same("int[][]{{1,2}}", () => Array(Array[Int](1, 2)), Ints2dExt, Ints2dSimple),
    same("Integer[][]{{1,2}}", () => Array(Array[Integer](1, 2)), Ints2dExt, Ints2dSimple),
    same("String[][]{{a}}", () => Array(Array[String]("a")), StringsExt, StringsSimple),
    same("byte[][]{{1}}", () => Array(Array[Byte](1)), ByteaExt, ByteaSimple),
    same("Long[]{1}", () => Array[java.lang.Long](1L), LongExt, LongSimple),
    same("Double[]{1.5}", () => Array[java.lang.Double](1.5), DoubleExt, DoubleSimple),
    same("Boolean[]{true}", () => Array[java.lang.Boolean](true), BooleanExt, BooleanSimple),
    same("java.sql.Date[]", () => Array(java.sql.Date.valueOf("2024-01-02")), DateExt, DateSimple),
    same("java.sql.Timestamp[]", () => Array(ts), TimestampExt, TimestampSimple),
    same("BigDecimal[]", () => Array(new java.math.BigDecimal("1.25")), BigDecimalExt, BigDecimalSimple),
    same(
      "UUID[]",
      () => Array(java.util.UUID.fromString("a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11")),
      UuidExt,
      UuidSimple
    ),
    inferred("Object[]{a,b} (Strings)", () => Array[Object]("a", "b"), StringsExt, StringsSimple),
    inferred(
      "Object[]{1,2} (Integers)",
      () => Array[Object](Integer.valueOf(1), Integer.valueOf(2)),
      IntegersExt,
      IntegersSimple
    ),
    inferred(
      "Number[]{1,2} (Integers)",
      () => Array[Number](Integer.valueOf(1), Integer.valueOf(2)),
      IntegersExt,
      IntegersSimple
    ),
    inferred("java.util.Date[]{Timestamp}", () => Array[java.util.Date](ts), TimestampExt, TimestampSimple),
    same("Object[]{a,1} (mixed)", () => Array[Object]("a", Integer.valueOf(1)), Rejected, Rejected),
    same(
      "Number[]{1,2L} (Integer and Long)",
      () => Array[Number](Integer.valueOf(1), java.lang.Long.valueOf(2L)),
      Rejected,
      Rejected
    )
  )

  /** The 14 element types of docs/ARRAYS.md 5.1. */
  val ElementTypes: List[String] = List(
    "int4", "int8", "int2", "float8", "numeric", "bool", "text", "varchar", "bytea", "date", "timestamptz",
    "uuid", "jsonb", "point"
  )

  /** (label, array, expected array_ndims (null for an empty array), expected cardinality). */
  val EmptyAndNullShapes: List[(String, () => Array[Object], Integer, Int)] = List(
    ("Object[]{}", () => new Array[Object](0), null, 0),
    ("String[]{}", () => new Array[String](0).asInstanceOf[Array[Object]], null, 0),
    ("Integer[]{}", () => new Array[Integer](0).asInstanceOf[Array[Object]], null, 0),
    ("Object[]{null}", () => new Array[Object](1), 1, 1),
    ("String[]{null}", () => new Array[String](1).asInstanceOf[Array[Object]], 1, 1),
    ("Integer[]{null}", () => new Array[Integer](1).asInstanceOf[Array[Object]], 1, 1),
    ("Object[]{null,null}", () => new Array[Object](2), 1, 2),
    ("String[]{null,null}", () => new Array[String](2).asInstanceOf[Array[Object]], 1, 2),
    ("Integer[]{null,null}", () => new Array[Integer](2).asInstanceOf[Array[Object]], 1, 2),
    ("String[1][1]{{null}}", () => Array.ofDim[String](1, 1).asInstanceOf[Array[Object]], 2, 1),
    ("Integer[1][1]{{null}}", () => Array.ofDim[Integer](1, 1).asInstanceOf[Array[Object]], 2, 1)
  )

  val ZeroElementNestedShapes: List[(String, () => Array[Object])] = List(
    ("Object[1][0]", () => Array.ofDim[Object](1, 0).asInstanceOf[Array[Object]]),
    ("String[1][0]", () => Array.ofDim[String](1, 0).asInstanceOf[Array[Object]]),
    ("Integer[1][0]", () => Array.ofDim[Integer](1, 0).asInstanceOf[Array[Object]])
  )

  /** pgjdbc, extended mode: the only (type, shape) pairs whose typed binary encoder turns T[1][0] into an
    * empty array (docs/arrays/jvm-array-probe.txt part A). Every other pair sends '{{}}' and gets 22P02.
    */
  val JvmZeroElementNestedOk: Set[(String, String)] =
    Set(("int4", "Integer[1][0]"), ("text", "String[1][0]"), ("varchar", "String[1][0]"))
