//> using scala 3.3.4
//> using dep org.postgresql:postgresql:42.7.10

// Research probe used on 2026-11-16 to produce docs/arrays/jvm-array-probe.txt (see docs/ARRAYS.md):
// how REAL pgjdbc 42.7.10 on the JVM binds Java arrays, to compare with the Native port. Same database
// and SQL contexts as NativeArrayProbe.scala. Not part of the build; it measures pgjdbc, not our driver.
// Run against the docker PostgreSQL:
//   scala-cli run docs/arrays/JvmArrayProbe.sc -- docs/arrays/jvm-array-probe.txt

import java.sql.{Connection, PreparedStatement, SQLException, Types}

val out = new java.lang.StringBuilder()
def line(s: String): Unit = { out.append(s).append('\n'); () }

def connect(simple: Boolean): Connection = {
  val props = new java.util.Properties()
  props.setProperty("user", "testuser")
  props.setProperty("password", "testpass")
  if (simple) props.setProperty("preferQueryMode", "simple")
  java.sql.DriverManager.getConnection("jdbc:postgresql://localhost:5432/test", props)
}

def attempt(f: => String): String =
  try f
  catch {
    case e: SQLException =>
      val m = String.valueOf(e.getMessage).replace('\n', ' ').replace("ERROR: ", "")
      val cut = Seq(m.indexOf("Hint:"), m.indexOf("Position:"), m.indexOf("Where:")).filter(_ >= 0).minOption.getOrElse(m.length)
      s"ERR ${e.getSQLState} ${m.take(cut).trim.take(90)}"
    case e: Throwable => s"EXC ${e.getClass.getName} ${String.valueOf(e.getMessage).take(70)}"
  }

def show(v: AnyRef): String = v match {
  case null => "null"
  case a: Array[AnyRef] => a.map(show).mkString("[", ",", "]")
  case b: Array[Byte] => b.mkString("bytes(", ",", ")")
  case o => o.toString
}

def firstRow(ps: PreparedStatement): String = {
  if (!ps.execute()) return s"upd=${ps.getUpdateCount}"
  val rs = ps.getResultSet
  if (!rs.next()) return "no rows"
  val md = rs.getMetaData
  (1 to md.getColumnCount).map { i =>
    val v = rs.getObject(i) match {
      case a: java.sql.Array => "Array" + show(a.getArray)
      case x => show(x)
    }
    s"${md.getColumnTypeName(i)}:$v"
  }.mkString(" | ")
}

// Java arrays with their real static/runtime types (distinct on the JVM, identical on Native)
def kinds(n: Int, nulls: Boolean): List[(String, AnyRef)] = List(
  "Object[]" -> new Array[AnyRef](n),
  "String[]" -> new Array[String](n),
  "Integer[]" -> new Array[Integer](n)
)
val emptyShapes: List[(String, AnyRef)] =
  kinds(0, false).map((k, a) => s"$k{}" -> a) ++
  kinds(1, true).map((k, a) => s"$k{null}" -> a) ++
  kinds(2, true).map((k, a) => s"$k{null,null}" -> a)
val nestedShapes: List[(String, AnyRef)] = List(
  "String[1][0]" -> Array.ofDim[String](1, 0),
  "Integer[1][0]" -> Array.ofDim[Integer](1, 0),
  "Object[1][0]" -> Array.ofDim[AnyRef](1, 0),
  "String[1][1]{{null}}" -> Array.ofDim[String](1, 1),
  "Integer[1][1]{{null}}" -> Array.ofDim[Integer](1, 1)
)
val nonEmpty: List[(String, AnyRef)] = List(
  "String[]{a,b}" -> Array[String]("a", "b"),
  "Integer[]{1,2}" -> Array[Integer](1, 2),
  "Object[]{a,b} (Strings)" -> Array[AnyRef]("a", "b"),
  "Object[]{1,2} (Integers)" -> Array[AnyRef](Integer.valueOf(1), Integer.valueOf(2)),
  "Object[]{a,1} (mixed)" -> Array[AnyRef]("a", Integer.valueOf(1)),
  "String[]{a,null}" -> Array[String]("a", null),
  "int[]{1,2}" -> Array[Int](1, 2),
  "int[][]{{1,2}}" -> Array(Array[Int](1, 2)),
  "Integer[][]{{1,2}}" -> Array(Array[Integer](1, 2)),
  "String[][]{{a}}" -> Array(Array[String]("a")),
  "byte[][]{{1}}" -> Array(Array[Byte](1)),
  "Long[]{1}" -> Array[java.lang.Long](1L),
  "Double[]{1.5}" -> Array[java.lang.Double](1.5),
  "Boolean[]{true}" -> Array[java.lang.Boolean](true),
  "java.sql.Date[]" -> Array(java.sql.Date.valueOf("2024-01-02")),
  "java.sql.Timestamp[]" -> Array(java.sql.Timestamp.valueOf("2024-01-02 03:04:05")),
  "BigDecimal[]" -> Array(new java.math.BigDecimal("1.25")),
  "UUID[]" -> Array(java.util.UUID.fromString("a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11")),
  "java.util.Date[]{Timestamp}" -> Array[java.util.Date](java.sql.Timestamp.valueOf("2024-01-02 03:04:05")),
  "Number[]{1,2}" -> Array[Number](Integer.valueOf(1), Integer.valueOf(2))
)

val contexts: List[(String, String)] = List(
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

val types = List("int4", "int8", "int2", "float8", "numeric", "bool", "text", "varchar", "bytea",
  "date", "timestamptz", "uuid", "jsonb", "point")

for (simple <- List(false, true)) {
  val mode = if (simple) "simple" else "extended"
  val con = connect(simple)
  val st = con.createStatement()
  st.execute("create temp table arrprobe(int_arr int4[], text_arr text[], date_arr date[])")
  st.close()

  // A: createArrayOf with empty / all-null / nested-empty arrays of each Java kind
  for (t <- types; (label, arr) <- emptyShapes ++ nestedShapes) {
    val r = attempt {
      val ps = con.prepareStatement(
        "select pg_typeof(x)::text, x::text, array_ndims(x), cardinality(x), x from (select ?::" + t + "[] as x) s")
      ps.setArray(1, con.createArrayOf(t, arr.asInstanceOf[Array[AnyRef]]))
      try firstRow(ps) finally ps.close()
    }
    line(f"A $mode%-8s $t%-11s $label%-22s $r")
  }

  // B: plain setObject(arr) on the JVM, empty/all-null/nested and non-empty
  for ((label, arr) <- emptyShapes ++ nestedShapes ++ nonEmpty; (cName, sql) <- contexts) {
    val r = attempt {
      val ps = con.prepareStatement(sql)
      try { ps.setObject(1, arr); firstRow(ps) } finally ps.close()
    }
    line(f"B $mode%-8s $label%-28s $cName%-26s $r")
  }

  // D: the pgjdbc ArrayTest.testSetObjectFromJavaArray scenario
  val strArray = Array[String]("a", "b", "c")
  val objCopy: Array[AnyRef] = java.util.Arrays.copyOf(strArray.asInstanceOf[Array[AnyRef]], 3, classOf[Array[AnyRef]])
  for ((label, f) <- List[(String, PreparedStatement => Unit)](
      "objCopy setObject(.., ARRAY)" -> (_.setObject(1, objCopy, Types.ARRAY)),
      "objCopy setObject(..)" -> (_.setObject(1, objCopy)),
      "strArray setObject(..)" -> (_.setObject(1, strArray)),
      "strArray setObject(.., ARRAY)" -> (_.setObject(1, strArray, Types.ARRAY)))) {
    val r = attempt {
      val ps = con.prepareStatement("insert into arrprobe(text_arr) values (?)")
      try { f(ps); s"ok upd=${ps.executeUpdate()}" } finally ps.close()
    }
    line(f"D $mode%-8s $label%-32s $r")
  }
  con.close()
}

val w = new java.io.FileWriter(args.headOption.getOrElse("jvm-array-probe.txt"))
w.write(out.toString); w.close()
println("done")
