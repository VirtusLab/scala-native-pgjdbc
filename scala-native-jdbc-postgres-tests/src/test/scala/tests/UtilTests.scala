/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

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

// This file holds six pgjdbc test classes from org/postgresql/test/util (ServerVersionTest,
// ServerVersionParseTest, HostSpecTest, ExpressionPropertiesTest, LruCacheTest,
// PGPropertyMaxResultBufferParserTest), one munit suite per class, named after it. They share one
// file because they were first ported together; the file name is what native-enabled-suites.txt
// lists, so splitting it would also mean updating that list.

/** Ported from pgjdbc's org.postgresql.test.util.ServerVersionTest. */
class ServerVersionTests extends munit.FunSuite:

  test("versionIncreases") {
    var prev: ServerVersion = null
    for serverVersion <- ServerVersion.values do
      if prev != null then
        assert(
          prev.getVersionNum() < serverVersion.getVersionNum(),
          s"$prev should be less than $serverVersion"
        )
      prev = serverVersion
  }

  test("versions") {
    assertEquals(ServerVersion.from("12.0").getVersionNum(), ServerVersion.v12.getVersionNum())
    assertEquals(ServerVersion.from("12.4").getVersionNum(), 120004)
    assertEquals(ServerVersion.from("11.0").getVersionNum(), ServerVersion.v11.getVersionNum())
    assertEquals(ServerVersion.from("11.6").getVersionNum(), 110006)
    assertEquals(ServerVersion.from("10.0").getVersionNum(), ServerVersion.v10.getVersionNum())
    assert(ServerVersion.v9_6.getVersionNum() < ServerVersion.from("9.6.4").getVersionNum())
  }

/** Ported from pgjdbc's org.postgresql.test.util.ServerVersionParseTest (parameterized `run`). */
class ServerVersionParseTests extends munit.FunSuite:

  // (versionString, versionNum, rejectReason)
  private val data: Seq[(String, Int, String | Null)] = Seq(
    /* 4 part version tests */
    ("7.4.0.0", 70400, null),
    ("9.0.0.0", 90000, null),
    ("9.0.1.0", 90001, null),
    ("9.2.1.0", 90201, null),
    ("7.4.0", 70400, null),
    ("9.0.0", 90000, null),
    ("9.0.1", 90001, null),
    ("9.2.1", 90201, null),
    /* Major only */
    ("7.4", 70400, null),
    ("9.0", 90000, null),
    ("9.2", 90200, null),
    ("9.6", 90600, null),
    ("10", 100000, null),
    ("11", 110000, null),
    ("12", 120000, null),
    /* Multidigit */
    ("9.4.10", 90410, null),
    ("9.20.10", 92010, null),
    /* After 10 */
    ("10.1", 100001, null),
    ("10.10", 100010, null),
    ("11.1", 110001, null),
    ("123.20", 1230020, null),
    /* Fail cases */
    ("9.20.100", -1, "Should've rejected three-digit minor version"),
    ("9.100.10", -1, "Should've rejected three-digit second part of major version"),
    ("10.100.10", -1, "10+ version should have 2 components only"),
    ("12345.1", -1, "Too big version number"),
    /* Preparsed */
    ("90104", 90104, null),
    ("090104", 90104, null),
    ("070400", 70400, null),
    ("100004", 100004, null),
    ("10000", 10000, null),
    /* --with-extra-version or beta/devel tags */
    ("9.4devel", 90400, null),
    ("9.4beta1", 90400, null),
    ("10devel", 100000, null),
    ("10beta1", 100000, null),
    ("10.1devel", 100001, null),
    ("10.1beta1", 100001, null),
    ("9.4.1bobs", 90401, null),
    ("9.4.1bobspatched9.4", 90401, null),
    ("9.4.1-bobs-patched-postgres-v2.2", 90401, null),
    /* Scala Native: not in pgjdbc's test; they check our replacement for NumberFormat */
    ("90401abc", -1, "Garbage after a preparsed version"),
    ("90401.", -1, "Dot after a preparsed version"),
    ("9.", 90000, null),
    ("9.x", 90000, null),
    ("10.", 100000, null),
    ("devel", 0, null),
    ("", 0, null),
  )

  for (versionString, versionNum, rejectReason) <- data do
    test(s"run($versionString, $versionNum, $rejectReason)") {
      try
        val version = ServerVersion.from(versionString)
        if rejectReason == null then
          assertEquals(version.getVersionNum(), versionNum, "Parsing " + versionString)
        else
          fail("Should fail to parse " + versionString + ", " + rejectReason)
      catch
        case e: NumberFormatException =>
          if rejectReason == null then throw e
    }

/** Ported from pgjdbc's org.postgresql.test.util.HostSpecTest. */
class HostSpecTests extends munit.FunSuite:

  override def afterEach(context: AfterEach): Unit =
    System.clearProperty("socksProxyHost")
    System.clearProperty("socksProxyPort")
    System.clearProperty("socksNonProxyHosts")

  test("shouldResolve") {
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolveWithEmptySocksProxyHost") {
    System.setProperty("socksProxyHost", "")
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolveWithWhiteSpaceSocksProxyHost") {
    System.setProperty("socksProxyHost", " ")
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolveWithSocksProxyHost") {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    val hostSpec = new HostSpec("example.com", 5432)
    assert(!hostSpec.shouldResolve())
  }

  test("shouldResolveWithSocksProxyHostWithLocalhost") {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    val hostSpec = new HostSpec("localhost", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolveWithSocksNonProxyHost") {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksNonProxyHosts", "example.com")
    val hostSpec = new HostSpec("example.com", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolveWithSocksNonProxyHosts") {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksNonProxyHosts", "example.com|localhost")
    val hostSpec = new HostSpec("example.com", 5432)
    assert(hostSpec.shouldResolve())
  }

  test("shouldResolveWithSocksNonProxyHostsNotMatching") {
    System.setProperty("socksProxyHost", "fake-socks-proxy")
    System.setProperty("socksNonProxyHosts", "example.com|localhost")
    val hostSpec = new HostSpec("example.org", 5432)
    assert(!hostSpec.shouldResolve())
  }

  test("shouldReturnEmptyLocalAddressBind") {
    val hostSpec = new HostSpec("example.org", 5432)
    assert(hostSpec.getLocalSocketAddress() == null)
  }

  test("shouldReturnLocalAddressBind") {
    val hostSpec = new HostSpec("example.org", 5432, "foo")
    assertEquals(hostSpec.getLocalSocketAddress(), "foo")
  }

/** Ported from pgjdbc's org.postgresql.test.util.ExpressionPropertiesTest. */
class ExpressionPropertiesTests extends munit.FunSuite:

  test("simpleReplace") {
    val p = new ExpressionProperties()
    p.put("server", "app1")
    p.put("file", "pgjdbc_${server}.txt")
    assertEquals(p.getProperty("file"), "pgjdbc_app1.txt", "${server} should be replaced")
  }

  test("replacementMissing") {
    val p = new ExpressionProperties()
    p.put("file", "pgjdbc_${server}.txt")
    assertEquals(p.getProperty("file"), "pgjdbc_${server}.txt",
      "${server} should be kept as is as there is no replacement")
  }

  test("multipleReplacements") {
    val p = new ExpressionProperties()
    p.put("server", "app1")
    p.put("file", "${server}${server}${server}${server}${server}")
    assertEquals(p.getProperty("file"), "app1app1app1app1app1",
      "All the ${server} entries should be replaced")
  }

  test("multipleParentProperties") {
    val p1 = new Properties()
    p1.setProperty("server", "app1_${app.type}")
    val p2 = new Properties()
    p2.setProperty("app.type", "production")

    val p = new ExpressionProperties(p1, p2)
    p.put("file", "pgjdbc_${server}.txt")

    assertEquals(p.getProperty("file"), "pgjdbc_app1_production.txt",
      "All the ${...} entries should be replaced")
  }

  test("rawValue") {
    val p = new ExpressionProperties()
    p.put("server", "app1")
    p.put("file", "${server}${server}${server}${server}${server}")
    assertEquals(p.getRawPropertyValue("file"), "${server}${server}${server}${server}${server}",
      "No replacements in raw value expected")
  }

/** Ported from pgjdbc's org.postgresql.test.util.LruCacheTest.
  *
  * JUnit's per-test instance + @BeforeEach become a fixture holding the cache and the expectation
  * state; `use` / `assertEvict` take it as a parameter.
  */
class LruCacheTests extends munit.FunSuite:
  import LruCacheTests.Entry

  private class State:
    val expectCreate = new Array[Integer](1)
    val expectEvict: java.util.Deque[Entry] = new java.util.ArrayDeque[Entry]()
    val dummy = new Entry(-999)
    val cache: LruCache[Integer, Entry] = new LruCache[Integer, Entry](
      4, 1000, false,
      new LruCache.CreateAction[Integer, Entry]:
        @throws[SQLException]
        override def create(key: Integer): Entry =
          assertEquals(key, expectCreate(0), "Unexpected create")
          new Entry(key)
      ,
      new LruCache.EvictAction[Entry]:
        @throws[SQLException]
        override def evict(entry: Entry): Unit =
          if expectEvict.isEmpty() then
            fail("Unexpected entry was evicted: " + entry)
          val expected = expectEvict.removeFirst()
          assertEquals(entry, expected, "Unexpected evict")
    )

  private val setUp = FunFixture[State](setup = _ => new State, teardown = _ => ())

  setUp.test("evictsByNumberOfEntries") { st =>
    var a: Entry = null
    var b: Entry = null
    var c: Entry = null
    var d: Entry = null
    var e: Entry = null

    a = use(st, 1)
    b = use(st, 2)
    c = use(st, 3)
    d = use(st, 4)
    e = use(st, 5, a)
  }

  setUp.test("evictsBySize") { st =>
    var a: Entry = null
    var b: Entry = null
    var c: Entry = null

    a = use(st, 330)
    b = use(st, 331)
    c = use(st, 332)
    use(st, 400, a, b)
  }

  setUp.test("evictsLeastRecentlyUsed") { st =>
    var a: Entry = null
    var b: Entry = null
    var c: Entry = null
    var d: Entry = null

    a = use(st, 1)
    b = use(st, 2)
    c = use(st, 3)
    a = use(st, 1) // reuse a
    use(st, 5)
    d = use(st, 4, b) // expect b to be evicted
  }

  setUp.test("cyclicReplacement") { st =>
    var a: Entry = null
    var b: Entry = null
    var c: Entry = null
    var d: Entry = null
    var e: Entry = null

    a = use(st, 1)
    b = use(st, 2)
    c = use(st, 3)
    d = use(st, 4)
    e = use(st, 5, a)

    for i <- 0 until 1000 do
      a = use(st, 1, b)
      b = use(st, 2, c)
      c = use(st, 3, d)
      d = use(st, 4, e)
      e = use(st, 5, a)
  }

  setUp.test("duplicateKey") { st =>
    var a: Entry = null

    a = use(st, 1)
    st.expectEvict.clear()
    st.expectEvict.add(a)
    // This overwrites the cache, evicting previous entry with exactly the same key
    st.cache.put(1, new Entry(1))
    assertEvict(st)
  }

  setUp.test("caching") { st =>
    var a: Entry = null
    var b: Entry = null
    var c: Entry = null
    var d: Entry = null
    var e: Entry = null

    a = use(st, 1)
    b = use(st, 2)
    c = use(st, 3)
    d = use(st, 4)

    for i <- 0 until 10000 do
      c = use(st, -3)
      b = use(st, -2)
      a = use(st, -1)
      e = use(st, 5, d)
      c = use(st, -3)
      b = use(st, -2)
      a = use(st, -1)
      d = use(st, 4, e)
  }

  @throws[SQLException]
  private def use(st: State, expectCreate: Int, expectEvict: Entry*): Entry =
    st.expectCreate(0) = if expectCreate <= 0 then -1 else expectCreate
    st.expectEvict.clear()
    st.expectEvict.addAll(java.util.Arrays.asList(expectEvict*))
    val a = st.cache.borrow(Math.abs(expectCreate))
    st.cache.put(a.id, a) // a
    assertEvict(st)
    a

  private def assertEvict(st: State): Unit =
    if !st.expectEvict.isEmpty() then
      fail("Some of the expected evictions not happened: " + st.expectEvict.toString())

object LruCacheTests:
  // Identity equality, like the Java class (no equals/hashCode override).
  private class Entry(val id: Int) extends CanEstimateSize:
    override def getSize(): Long = id.toLong
    override def toString(): String = "Entry{" + "id=" + id + '}'

/** Ported from pgjdbc's org.postgresql.test.util.PGPropertyMaxResultBufferParserTest. */
class PGPropertyMaxResultBufferParserTests extends munit.FunSuite:

  private def heapMax: Long =
    ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()

  private def data(): Seq[(String | Null, Long)] = Seq(
    ("100", 100L),
    ("10K", 10L * 1000),
    ("25M", 25L * 1000 * 1000),
    // next two should be too big
    ("35G", (0.90 * heapMax).toLong),
    ("1T", (0.90 * heapMax).toLong),
    // percent test
    ("5p", (0.05 * heapMax).toLong),
    ("10pct", (0.10 * heapMax).toLong),
    ("15percent", (0.15 * heapMax).toLong),
    // for testing empty property
    ("", -1L),
    (null, -1L),
  )

  // The empty string is shown as <empty> in the test name only, so the name stays readable
  // ("getMaxResultBufferValue(, -1)" otherwise); the parsed value is still "".
  for (valueToParse, expectedResult) <- data() do
    test(s"getMaxResultBufferValue(${if valueToParse == "" then "<empty>" else valueToParse}, $expectedResult)") {
      // assertDoesNotThrow: an exception fails the test either way
      val result = PGPropertyMaxResultBufferParser.parseProperty(valueToParse)
      assertEquals(result, expectedResult)
    }

  test("getMaxResultBufferValueException") {
    intercept[PSQLException] {
      val ignore = PGPropertyMaxResultBufferParser.parseProperty("abc")
    }
  }
