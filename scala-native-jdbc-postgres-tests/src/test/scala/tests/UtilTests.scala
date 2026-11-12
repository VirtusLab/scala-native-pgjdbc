package tests

import org.postgresql.core.ServerVersion
import org.postgresql.util.HostSpec
import org.postgresql.util.ExpressionProperties
import org.postgresql.util.CanEstimateSize
import org.postgresql.util.LruCache
import org.postgresql.util.PGPropertyMaxResultBufferParser
import org.postgresql.util.PSQLException

import java.lang.management.ManagementFactory
import java.sql.SQLException
import java.util.Properties

class ServerVersionTests extends munit.FunSuite:

  test("version numbers increase monotonically".ignore) {
    var prev: ServerVersion = null
    for sv <- ServerVersion.values do
      if prev != null then
        assert(
          prev.getVersionNum() < sv.getVersionNum(),
          s"$prev should be less than $sv"
        )
      prev = sv
  }

  test("v12 matches parsed 12.0".ignore) {
    assertEquals(
      ServerVersion.v12.getVersionNum(),
      ServerVersion.from("12.0").getVersionNum()
    )
  }

  test("parsed 12.4 is 120004".ignore) {
    assertEquals(120004, ServerVersion.from("12.4").getVersionNum())
  }

  test("v11 matches parsed 11.0".ignore) {
    assertEquals(
      ServerVersion.v11.getVersionNum(),
      ServerVersion.from("11.0").getVersionNum()
    )
  }

  test("parsed 11.6 is 110006".ignore) {
    assertEquals(110006, ServerVersion.from("11.6").getVersionNum())
  }

  test("v10 matches parsed 10.0".ignore) {
    assertEquals(
      ServerVersion.v10.getVersionNum(),
      ServerVersion.from("10.0").getVersionNum()
    )
  }

  test("v9_6 is less than parsed 9.6.4".ignore) {
    assert(
      ServerVersion.v9_6
        .getVersionNum() < ServerVersion.from("9.6.4").getVersionNum()
    )
  }

class ServerVersionParseTests extends munit.FunSuite:

  private val validCases: Seq[(String, Int)] = Seq(
    // 4 part version tests
    ("7.4.0.0", 70400),
    ("9.0.0.0", 90000),
    ("9.0.1.0", 90001),
    ("9.2.1.0", 90201),
    ("7.4.0", 70400),
    ("9.0.0", 90000),
    ("9.0.1", 90001),
    ("9.2.1", 90201),
    // Major only
    ("7.4", 70400),
    ("9.0", 90000),
    ("9.2", 90200),
    ("9.6", 90600),
    ("10", 100000),
    ("11", 110000),
    ("12", 120000),
    // Multidigit
    ("9.4.10", 90410),
    ("9.20.10", 92010),
    // After 10
    ("10.1", 100001),
    ("10.10", 100010),
    ("11.1", 110001),
    ("123.20", 1230020),
    // Preparsed
    ("90104", 90104),
    ("090104", 90104),
    ("070400", 70400),
    ("100004", 100004),
    ("10000", 10000),
    // --with-extra-version or beta/devel tags
    ("9.4devel", 90400),
    ("9.4beta1", 90400),
    ("10devel", 100000),
    ("10beta1", 100000),
    ("10.1devel", 100001),
    ("10.1beta1", 100001),
    ("9.4.1bobs", 90401),
    ("9.4.1bobspatched9.4", 90401),
    ("9.4.1-bobs-patched-postgres-v2.2", 90401)
  )

  private val rejectCases: Seq[(String, String)] = Seq(
    ("9.20.100", "Should've rejected three-digit minor version"),
    ("9.100.10", "Should've rejected three-digit second part of major version"),
    ("10.100.10", "10+ version should have 2 components only"),
    ("12345.1", "Too big version number")
  )

  for (versionString, expected) <- validCases do
    test(s"parse valid version: $versionString -> $expected".ignore) {
      assertEquals(
        expected,
        ServerVersion.from(versionString).getVersionNum(),
        s"Parsing $versionString"
      )
    }

  for (versionString, reason) <- rejectCases do
    test(s"reject invalid version: $versionString ($reason)".ignore) {
      intercept[NumberFormatException] {
        ServerVersion.from(versionString)
      }
    }

class HostSpecTests extends munit.FunSuite:

  override def afterEach(context: AfterEach): Unit =
    System.clearProperty("socksProxyHost")
    System.clearProperty("socksProxyPort")
    System.clearProperty("socksNonProxyHosts")

  test("shouldResolve with no proxy".ignore) {
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolve with empty socksProxyHost".ignore) {
    System.setProperty("socksProxyHost", "")
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolve with whitespace socksProxyHost".ignore) {
    System.setProperty("socksProxyHost", " ")
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolve with socksProxyHost set".ignore) {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    val hostSpec = new HostSpec("example.com", 5432)
    assert(!hostSpec.shouldResolve())
  }

  test("shouldResolve with socksProxyHost and localhost".ignore) {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolve with socksNonProxyHost matching".ignore) {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksNonProxyHosts", "example.com")
    val hostSpec = new HostSpec("example.com", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolve with socksNonProxyHosts pipe-separated matching".ignore) {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksNonProxyHosts", "example.com|localhost")
    val hostSpec = new HostSpec("example.com", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolve with socksNonProxyHosts not matching".ignore) {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksNonProxyHosts", "example.com|localhost")
    val hostSpec = new HostSpec("example.org", 5432)
    assert(!hostSpec.shouldResolve())
  }

  test("empty local address bind returns null".ignore) {
    val hostSpec = new HostSpec("example.org", 5432)
    assert(hostSpec.getLocalSocketAddress() == null)
  }

  test("local address bind returns configured value".ignore) {
    val hostSpec = new HostSpec("example.org", 5432, "foo")
    assertEquals("foo", hostSpec.getLocalSocketAddress())
  }

class ExpressionPropertiesTests extends munit.FunSuite:

  test("simple replacement".ignore) {
    val p = new ExpressionProperties()
    p.put("server", "app1")
    p.put("file", "pgjdbc_${server}.txt")
    assertEquals("pgjdbc_app1.txt", p.getProperty("file"))
  }

  test("missing replacement kept as-is".ignore) {
    val p = new ExpressionProperties()
    p.put("file", "pgjdbc_${server}.txt")
    assertEquals("pgjdbc_${server}.txt", p.getProperty("file"))
  }

  test("multiple replacements".ignore) {
    val p = new ExpressionProperties()
    p.put("server", "app1")
    p.put("file", "${server}${server}${server}${server}${server}")
    assertEquals("app1app1app1app1app1", p.getProperty("file"))
  }

  test("multiple parent properties".ignore) {
    val p1 = new Properties()
    p1.setProperty("server", "app1_${app.type}")
    val p2 = new Properties()
    p2.setProperty("app.type", "production")

    val p = new ExpressionProperties(p1, p2)
    p.put("file", "pgjdbc_${server}.txt")
    assertEquals("pgjdbc_app1_production.txt", p.getProperty("file"))
  }

  test("raw value returns unexpanded expression".ignore) {
    val p = new ExpressionProperties()
    p.put("server", "app1")
    p.put("file", "${server}${server}${server}${server}${server}")
    assertEquals(
      "${server}${server}${server}${server}${server}",
      p.getRawPropertyValue("file")
    )
  }

class LruCacheTests extends munit.FunSuite:

  private class Entry(val id: Int) extends CanEstimateSize:
    override def getSize(): Long = id.toLong
    override def toString(): String = s"Entry{id=$id}"
    override def equals(other: Any): Boolean = other match
      case e: Entry => e.id == id
      case _        => false
    override def hashCode(): Int = id

  private def makeCache(
      expectCreateKey: Array[Int],
      expectEvict: collection.mutable.ArrayDeque[Entry]
  ): LruCache[Integer, Entry] =
    new LruCache[Integer, Entry](
      4,
      1000,
      false,
      new LruCache.CreateAction[Integer, Entry]:
        override def create(key: Integer): Entry =
          assertEquals(expectCreateKey(0), key.intValue(), "Unexpected create")
          new Entry(key)
      ,
      new LruCache.EvictAction[Entry]:
        override def evict(entry: Entry): Unit =
          assert(expectEvict.nonEmpty, s"Unexpected entry was evicted: $entry")
          val expected = expectEvict.removeHead()
          assertEquals(expected, entry, "Unexpected evict")
    )

  private def use(
      cache: LruCache[Integer, Entry],
      expectCreateKey: Array[Int],
      expectEvict: collection.mutable.ArrayDeque[Entry],
      key: Int,
      evictions: Entry*
  ): Entry =
    expectCreateKey(0) = if key > 0 then key else -1
    expectEvict.clear()
    expectEvict.appendAll(evictions)
    val e = cache.borrow(Math.abs(key))
    cache.put(e.id, e)
    assert(
      expectEvict.isEmpty,
      "Some of the expected evictions not happened: " + expectEvict.toString
    )
    e

  test("evicts by number of entries".ignore) {
    val expectCreateKey = Array(-1)
    val expectEvict = collection.mutable.ArrayDeque.empty[Entry]
    val cache = makeCache(expectCreateKey, expectEvict)

    val a = use(cache, expectCreateKey, expectEvict, 1)
    val b = use(cache, expectCreateKey, expectEvict, 2)
    val c = use(cache, expectCreateKey, expectEvict, 3)
    val d = use(cache, expectCreateKey, expectEvict, 4)
    val e = use(cache, expectCreateKey, expectEvict, 5, a)
  }

  test("evicts by size".ignore) {
    val expectCreateKey = Array(-1)
    val expectEvict = collection.mutable.ArrayDeque.empty[Entry]
    val cache = makeCache(expectCreateKey, expectEvict)

    val a = use(cache, expectCreateKey, expectEvict, 330)
    val b = use(cache, expectCreateKey, expectEvict, 331)
    val c = use(cache, expectCreateKey, expectEvict, 332)
    use(cache, expectCreateKey, expectEvict, 400, a, b)
  }

  test("evicts least recently used".ignore) {
    val expectCreateKey = Array(-1)
    val expectEvict = collection.mutable.ArrayDeque.empty[Entry]
    val cache = makeCache(expectCreateKey, expectEvict)

    var a = use(cache, expectCreateKey, expectEvict, 1)
    val b = use(cache, expectCreateKey, expectEvict, 2)
    val c = use(cache, expectCreateKey, expectEvict, 3)
    a = use(cache, expectCreateKey, expectEvict, 1) // reuse a
    use(cache, expectCreateKey, expectEvict, 5)
    val d = use(cache, expectCreateKey, expectEvict, 4, b) // expect b evicted
  }

  test("cyclic replacement".ignore) {
    val expectCreateKey = Array(-1)
    val expectEvict = collection.mutable.ArrayDeque.empty[Entry]
    val cache = makeCache(expectCreateKey, expectEvict)

    var a = use(cache, expectCreateKey, expectEvict, 1)
    var b = use(cache, expectCreateKey, expectEvict, 2)
    var c = use(cache, expectCreateKey, expectEvict, 3)
    var d = use(cache, expectCreateKey, expectEvict, 4)
    var e = use(cache, expectCreateKey, expectEvict, 5, a)

    for _ <- 0 until 1000 do
      a = use(cache, expectCreateKey, expectEvict, 1, b)
      b = use(cache, expectCreateKey, expectEvict, 2, c)
      c = use(cache, expectCreateKey, expectEvict, 3, d)
      d = use(cache, expectCreateKey, expectEvict, 4, e)
      e = use(cache, expectCreateKey, expectEvict, 5, a)
  }

  test("duplicate key".ignore) {
    val expectCreateKey = Array(-1)
    val expectEvict = collection.mutable.ArrayDeque.empty[Entry]
    val cache = makeCache(expectCreateKey, expectEvict)

    val a = use(cache, expectCreateKey, expectEvict, 1)
    expectEvict.clear()
    expectEvict.append(a)
    cache.put(1, new Entry(1))
    assert(
      expectEvict.isEmpty,
      "Some of the expected evictions not happened: " + expectEvict.toString
    )
  }

  test("caching".ignore) {
    val expectCreateKey = Array(-1)
    val expectEvict = collection.mutable.ArrayDeque.empty[Entry]
    val cache = makeCache(expectCreateKey, expectEvict)

    var a = use(cache, expectCreateKey, expectEvict, 1)
    var b = use(cache, expectCreateKey, expectEvict, 2)
    var c = use(cache, expectCreateKey, expectEvict, 3)
    var d = use(cache, expectCreateKey, expectEvict, 4)

    for _ <- 0 until 10000 do
      c = use(cache, expectCreateKey, expectEvict, -3)
      b = use(cache, expectCreateKey, expectEvict, -2)
      a = use(cache, expectCreateKey, expectEvict, -1)
      var e = use(cache, expectCreateKey, expectEvict, 5, d)
      c = use(cache, expectCreateKey, expectEvict, -3)
      b = use(cache, expectCreateKey, expectEvict, -2)
      a = use(cache, expectCreateKey, expectEvict, -1)
      d = use(cache, expectCreateKey, expectEvict, 4, e)
  }

class PGPropertyMaxResultBufferParserTests extends munit.FunSuite:

  private val heapMax =
    ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()

  private val validCases: Seq[(String, Long)] = Seq(
    ("100", 100L),
    ("10K", 10L * 1000),
    ("25M", 25L * 1000 * 1000),
    ("35G", (0.90 * heapMax).toLong),
    ("1T", (0.90 * heapMax).toLong),
    ("5p", (0.05 * heapMax).toLong),
    ("10pct", (0.10 * heapMax).toLong),
    ("15percent", (0.15 * heapMax).toLong),
    ("", -1L)
  )

  for (value, expected) <- validCases do
    val label = if value.isEmpty then "<empty>" else value
    test(s"parse max result buffer: $label -> $expected".ignore) {
      val result = PGPropertyMaxResultBufferParser.parseProperty(value)
      assertEquals(expected, result)
    }

  test("parse max result buffer: null -> -1".ignore) {
    val result = PGPropertyMaxResultBufferParser.parseProperty(null)
    assertEquals(-1L, result)
  }

  test("parse max result buffer: 'abc' throws PSQLException".ignore) {
    intercept[PSQLException] {
      PGPropertyMaxResultBufferParser.parseProperty("abc")
    }
  }
