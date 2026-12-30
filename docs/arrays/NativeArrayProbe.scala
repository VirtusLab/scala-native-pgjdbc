/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

// Research probe used on 2026-11-16 to produce docs/arrays/native-array-probe.txt (see docs/ARRAYS.md).
// Not part of the build. To rerun: copy into scala-native-jdbc-postgres/src/test/scala/, run
//   sbtn "scala-native-jdbc-postgres/testOnly ArrayEmptyProbe"
// against the docker PostgreSQL, take ./array-probe.txt from the repository root, then delete the copy.
//
// Strategies S1-S4 emulate, through public API, what the driver could send for a Java array whose
// element type cannot be recovered on Scala Native (empty or all-null): S1 an untyped literal
// (Oid.UNSPECIFIED), S2 text[], S3 varchar[] (what pgjdbc sends for a JVM String[]), S4 int4[] (what
// pgjdbc sends for a JVM Integer[]). S0 is plain setObject(arr) through the port as of Slice 2.

import munit.FunSuite

import java.sql.{Connection, PreparedStatement, SQLException, Types}

class ArrayEmptyProbe extends FunSuite {
  private def connect(simple: Boolean): Connection = {
    val url = sys.env.getOrElse("PG_TEST_URL", "jdbc:postgresql://localhost:5432/test")
    val props = new java.util.Properties()
    props.setProperty("user", sys.env.getOrElse("PG_TEST_USER", "testuser"))
    props.setProperty("password", sys.env.getOrElse("PG_TEST_PASSWORD", "testpass"))
    if (simple) props.setProperty("preferQueryMode", "simple")
    new org.postgresql.Driver().connect(url, props).nn
  }

  private val out = new java.lang.StringBuilder()
  private def line(s: String): Unit = { out.append(s).append('\n'); () }

  private def attempt(f: => String): String =
    try f
    catch {
      case e: SQLException =>
        val m = String.valueOf(e.getMessage).replace('\n', ' ')
        s"ERR ${e.getSQLState} ${m.take(90)}"
      case e: Throwable => s"EXC ${e.getClass.getName} ${String.valueOf(e.getMessage).take(70)}"
    }

  private def show(v: AnyRef): String = v match {
    case null => "null"
    case a: Array[AnyRef] => a.map(show).mkString("[", ",", "]")
    case b: Array[Byte] => b.mkString("bytes(", ",", ")")
    case o => o.toString
  }

  private def firstRow(ps: PreparedStatement): String = {
    val hasRs = ps.execute()
    if (!hasRs) return s"upd=${ps.getUpdateCount}"
    val rs = ps.getResultSet
    if (!rs.next()) return "no rows"
    val md = rs.getMetaData
    (1 to md.getColumnCount).map { i =>
      val o = rs.getObject(i)
      val v = o match {
        case a: java.sql.Array => "Array" + show(a.getArray)
        case x => show(x)
      }
      s"${md.getColumnTypeName(i)}:$v"
    }.mkString(" | ")
  }

  private val empties: List[(String, AnyRef)] = List(
    "{}" -> Array[AnyRef](),
    "{null}" -> Array[AnyRef](null),
    "{null,null}" -> Array[AnyRef](null, null),
    "{{}}" -> Array[AnyRef](Array[AnyRef]()),
    "{{null}}" -> Array[AnyRef](Array[AnyRef](null))
  )

  // NOTE: part A's query has no context that types the parameter in simple mode
  // ("select ... from (select ? as x)"), so every simple-mode row of part A fails with
  // "array_ndims(text)": pgjdbc never casts array parameters in simple mode. The JVM probe
  // (JvmArrayProbe.sc) uses "?::<type>[]" instead and shows the simple-mode values.
  private def partA(con: Connection, mode: String): Unit = {
    line(s"\n## A. createArrayOf + setArray, mode=$mode")
    val types = List("int4", "int8", "int2", "float8", "numeric", "bool", "text", "varchar", "bytea",
      "date", "timestamptz", "uuid", "jsonb", "point")
    for (t <- types; (label, arr) <- empties) {
      val r = attempt {
        val ps = con.prepareStatement(
          "select pg_typeof(x)::text, x::text, array_ndims(x), cardinality(x), x from (select ? as x) s")
        ps.setArray(1, con.createArrayOf(t, arr.asInstanceOf[Array[AnyRef]]))
        try firstRow(ps) finally ps.close()
      }
      line(f"A $mode%-8s $t%-11s $label%-12s $r")
    }
  }

  private val strategies: List[(String, (Connection, PreparedStatement, AnyRef, String) => Unit)] = List(
    "S0 setObject(arr) [port today]" -> ((c, ps, a, lit) => ps.setObject(1, a)),
    "S1 unknown literal" -> ((c, ps, a, lit) => ps.setObject(1, lit, Types.OTHER)),
    "S2 text[]" -> ((c, ps, a, lit) => ps.setArray(1, c.createArrayOf("text", a.asInstanceOf[Array[AnyRef]]))),
    "S3 varchar[] (JVM String[])" -> ((c, ps, a, lit) => ps.setArray(1, c.createArrayOf("varchar", a.asInstanceOf[Array[AnyRef]]))),
    "S4 int4[] (JVM Integer[])" -> ((c, ps, a, lit) => ps.setArray(1, c.createArrayOf("int4", a.asInstanceOf[Array[AnyRef]])))
  )

  private val contexts: List[(String, String)] = List(
    "C1 insert int[] col" -> "insert into arrprobe(int_arr) values (?)",
    "C2 insert text[] col" -> "insert into arrprobe(text_arr) values (?)",
    "C3 insert date[] col" -> "insert into arrprobe(date_arr) values (?)",
    "C4 update int[] col" -> "update arrprobe set int_arr = ? where false",
    "C5 where int_arr = ?" -> "select count(*) from arrprobe where int_arr = ?",
    "C6 1 = any(?)" -> "select 1 = any(?)",
    "C7 'a' = any(?)" -> "select 'a' = any(?)",
    "C8 select ? (no ctx)" -> "select ?",
    "C9 cardinality(?)" -> "select cardinality(?)",
    "C10 array_length(?,1)" -> "select array_length(?, 1)",
    "C11 ?::int[]" -> "select ?::int[]",
    "C12 unnest(?)" -> "select count(*) from unnest(?)",
    "C13 int_arr || ?" -> "select '{1}'::int[] || ?",
    "C14 int_arr @> ?" -> "select '{1}'::int[] @> ?",
    "C15 coalesce(int[],?)" -> "select coalesce(null::int[], ?)",
    "C16 array_to_string(?,',')" -> "select array_to_string(?, ',')"
  )

  private def partB(con: Connection, mode: String): Unit = {
    line(s"\n## B. setObject strategies for arrays without element info, mode=$mode")
    for ((label, arr) <- empties.take(3); (sName, s) <- strategies; (cName, sql) <- contexts) {
      val r = attempt {
        val ps = con.prepareStatement(sql)
        try {
          s(con, ps, arr, label.replace("null", "NULL"))
          firstRow(ps)
        } finally ps.close()
      }
      line(f"B $mode%-8s $label%-12s $sName%-32s $cName%-26s $r")
    }
  }

  private def partC(con: Connection, mode: String): Unit = {
    line(s"\n## C. statement reuse past prepareThreshold, mixing typed and unknown, mode=$mode")
    val r = attempt {
      val ps = con.prepareStatement("insert into arrprobe(text_arr) values (?)")
      val sb = new java.lang.StringBuilder()
      for (i <- 0 until 12) {
        if (i % 3 == 2) ps.setObject(1, "{}", Types.OTHER)
        else ps.setArray(1, con.createArrayOf("varchar", Array[AnyRef]("a", "b")))
        sb.append(ps.executeUpdate())
      }
      ps.close()
      s"ok updates=$sb"
    }
    line(s"C $mode $r")
  }

  test("probe") {
    for (simple <- List(false, true)) {
      val mode = if (simple) "simple" else "extended"
      val con = connect(simple)
      try {
        val st = con.createStatement()
        st.execute("create temp table arrprobe(int_arr int4[], text_arr text[], date_arr date[])")
        st.close()
        partA(con, mode)
        partB(con, mode)
        partC(con, mode)
      } finally con.close()
    }
    val w = new java.io.FileWriter("array-probe.txt")
    w.write(out.toString); w.close()
  }
}
