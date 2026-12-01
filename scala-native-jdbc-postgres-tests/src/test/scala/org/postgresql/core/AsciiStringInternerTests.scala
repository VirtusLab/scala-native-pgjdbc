/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Arrays
import java.util.concurrent.{Callable, ExecutorService, Executors, ThreadLocalRandom}
import java.util.concurrent.atomic.LongAdder

/** Ported from pgjdbc's core/AsciiStringInternerTest.java.
  *
  * Lives in package org.postgresql.core (like pgjdbc's test) because AsciiStringInterner is
  * package-private.
  *
  * @author Brett Okken
  */
class AsciiStringInternerTests extends munit.FunSuite:

  test("canonicalValue") {
    val interner = new AsciiStringInterner()
    val s1 = "testCanonicalValue"
    val bytes = s1.getBytes(StandardCharsets.US_ASCII)
    val interned = interner.getString(bytes, 0, bytes.length, null)

    // interned value should be equal
    assertEquals(interned, s1)
    // but should be different instance
    assert(!(s1 eq interned))
    // asking for it again, however should return same instance
    assert(interned eq interner.getString(bytes, 0, bytes.length, null))

    // now show that we can get the value back from a different byte[]
    val bytes2 = new Array[Byte](128)
    System.arraycopy(bytes, 0, bytes2, 73, bytes.length)
    assert(interned eq interner.getString(bytes2, 73, bytes.length, null))

    // now we will mutate the original byte[] to show that does not affect the map
    Arrays.fill(bytes, 13.toByte)
    assert(interned eq interner.getString(bytes2, 73, bytes.length, null))
  }

  test("stagedValue") {
    val interner = new AsciiStringInterner()
    val s1 = "testStagedValue"
    interner.putString(s1)
    val bytes = s1.getBytes(StandardCharsets.US_ASCII)
    val interned = interner.getString(bytes, 0, bytes.length, null)
    // should be same instance
    assert(s1 eq interned)
    // asking for it again should also return same instance
    assert(s1 eq interner.getString(bytes, 0, bytes.length, null))

    // now show that we can get the value back from a different byte[]
    val bytes2 = new Array[Byte](128)
    System.arraycopy(bytes, 0, bytes2, 73, bytes.length)
    assert(s1 eq interner.getString(bytes2, 73, bytes.length, null))
  }

  test("nonAsciiValue") {
    val encoding = Encoding.getJVMEncoding("UTF-8")
    val interner = new AsciiStringInterner()
    val s1 = "testNonAsciiValue" + 'π' // add multi-byte to string to make invalid for intern
    val bytes = s1.getBytes(StandardCharsets.UTF_8)
    val interned = interner.getString(bytes, 0, bytes.length, encoding)

    // interned value should be equal
    assertEquals(interned, s1)
    // but should be different instance
    assert(!(s1 eq interned))
    // asking for it again should again return a different instance
    val interned2 = interner.getString(bytes, 0, bytes.length, encoding)
    assertEquals(interned2, s1)
    assert(!(s1 eq interned2))
    assert(!(interned eq interned2))
  }

  test("testToString") {
    val interner = new AsciiStringInterner()
    assertEquals(interner.toString(), "AsciiStringInterner []", "empty")
    interner.putString("s1")
    assertEquals(interner.toString(), "AsciiStringInterner ['s1']", "empty")
    interner.getString("s2".getBytes(StandardCharsets.US_ASCII), 0, 2, null)
    assertEquals(interner.toString(), "AsciiStringInterner ['s1', 's2']", "empty")
  }

  test("garbageCleaning") {
    val bytes = new Array[Byte](100000)
    for i <- 0 until 100000 do
      bytes(i) = ThreadLocalRandom.current().nextInt(128).toByte
    val interner = new AsciiStringInterner()
    val length = new LongAdder()
    val c: Callable[Void] = () =>
      for _ <- 0 until 25000 do
        val str =
          try interner.getString(bytes, 0, ThreadLocalRandom.current().nextInt(1000, bytes.length), null)
          catch
            case e: IOException => throw new IllegalStateException(e)
        length.add(str.length().toLong)
      null
    val exec: ExecutorService = Executors.newCachedThreadPool()
    try
      exec.invokeAll(Arrays.asList(c, c, c, c))
    finally
      exec.shutdown()
    // this is really just done to make sure java cannot tell that nothing is really being done
    assert(length.sum() > 0)
  }

end AsciiStringInternerTests
