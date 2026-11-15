/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.US_ASCII
import java.security.{
  InvalidKeyException,
  MessageDigest,
  NoSuchAlgorithmException,
  NoSuchProviderException,
  SecureRandom
}
import java.security.spec.InvalidKeySpecException
import javax.crypto.{Mac, SecretKeyFactory, ShortBufferException}
import javax.crypto.interfaces.PBEKey
import javax.crypto.spec.{PBEKeySpec, SecretKeySpec}

/** Tests for the OpenSSL-backed `java.security` / `javax.crypto` shims, with
  * published test vectors (FIPS 180, RFC 1321, RFC 4231, RFC 7914 / RFC 6070).
  */
class CryptoShimTest extends munit.FunSuite {

  private def hex(b: Array[Byte]): String =
    b.map(x => f"${x & 0xff}%02x").mkString

  private def unhex(s: String): Array[Byte] =
    s.grouped(2).map(Integer.parseInt(_, 16).toByte).toArray

  private def ascii(s: String): Array[Byte] = s.getBytes(US_ASCII)

  private def digestHex(alg: String, s: String): String =
    hex(MessageDigest.getInstance(alg).digest(ascii(s)))

  // ---- MessageDigest ----

  test("MD5 vectors (RFC 1321)") {
    assertEquals(digestHex("MD5", ""), "d41d8cd98f00b204e9800998ecf8427e")
    assertEquals(digestHex("MD5", "abc"), "900150983cd24fb0d6963f7d28e17f72")
  }

  test("SHA-1 vectors (FIPS 180)") {
    assertEquals(
      digestHex("SHA-1", ""),
      "da39a3ee5e6b4b0d3255bfef95601890afd80709"
    )
    assertEquals(
      digestHex("SHA-1", "abc"),
      "a9993e364706816aba3e25717850c26c9cd0d89d"
    )
  }

  test("SHA-256 vectors (FIPS 180)") {
    assertEquals(
      digestHex("SHA-256", ""),
      "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    )
    assertEquals(
      digestHex("SHA-256", "abc"),
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    )
  }

  test("SHA-384 vector (FIPS 180)") {
    assertEquals(
      digestHex("SHA-384", "abc"),
      "cb00753f45a35e8bb5a03d699ac65007272c32ab0eded1631a8b605a43ff5bed" +
        "8086072ba1e7cc2358baeca134c825a7"
    )
  }

  test("SHA-512 vectors (FIPS 180)") {
    assertEquals(
      digestHex("SHA-512", ""),
      "cf83e1357eefb8bdf1542850d66d8007d620e4050b5715dc83f4a921d36ce9ce" +
        "47d0d13c5d85f2b0ff8318d2877eec2f63b931bd47417a81a538327af927da3e"
    )
    assertEquals(
      digestHex("SHA-512", "abc"),
      "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a" +
        "2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f"
    )
  }

  test("digest lengths and algorithm names") {
    val expected = List(
      "MD5" -> 16,
      "SHA-1" -> 20,
      "SHA-224" -> 28,
      "SHA-256" -> 32,
      "SHA-384" -> 48,
      "SHA-512" -> 64,
      "SHA3-256" -> 32
    )
    for ((alg, len) <- expected) {
      val md = MessageDigest.getInstance(alg)
      assertEquals(md.getDigestLength(), len, alg)
      assertEquals(md.getAlgorithm(), alg)
      assertEquals(md.digest().length, len, alg)
    }
  }

  test("algorithm names are case-insensitive and accept JDK aliases") {
    val abc = "a9993e364706816aba3e25717850c26c9cd0d89d"
    for (alg <- List("sha-1", "SHA", "sha1", "Sha-1")) {
      assertEquals(digestHex(alg, "abc"), abc, alg)
      assertEquals(MessageDigest.getInstance(alg).getAlgorithm(), alg)
    }
    assertEquals(
      digestHex("sha256", "abc"),
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    )
  }

  test("streaming update in pieces equals one-shot digest") {
    val data = ascii("The quick brown fox jumps over the lazy dog" * 37)
    val oneShot = MessageDigest.getInstance("SHA-256").digest(data)

    val md = MessageDigest.getInstance("SHA-256")
    md.update(data, 0, 10)
    md.update(data(10))
    md.update(java.util.Arrays.copyOfRange(data, 11, 500))
    md.update(ByteBuffer.wrap(data, 500, 300))
    val direct = ByteBuffer.allocateDirect(data.length - 800)
    direct.put(data, 800, data.length - 800).flip()
    md.update(direct)
    assertEquals(direct.remaining(), 0)
    assertEquals(hex(md.digest()), hex(oneShot))
  }

  test("digest resets the state; reset discards pending input") {
    val md = MessageDigest.getInstance("MD5")
    md.update(ascii("abc"))
    assertEquals(hex(md.digest()), "900150983cd24fb0d6963f7d28e17f72")
    // after digest() the state is initial again
    assertEquals(hex(md.digest()), "d41d8cd98f00b204e9800998ecf8427e")

    md.update(ascii("garbage"))
    md.reset()
    md.update(ascii("abc"))
    assertEquals(hex(md.digest()), "900150983cd24fb0d6963f7d28e17f72")
  }

  test("pgjdbc MD5Digest-style two-round usage") {
    // md5(md5(password || user) || salt), as MD5Digest.encode computes it
    val md = MessageDigest.getInstance("MD5")
    md.update(ascii("password"))
    md.update(ascii("user"))
    val inner = hex(md.digest())
    assertEquals(
      inner,
      hex(MessageDigest.getInstance("MD5").digest(ascii("passworduser")))
    )
    md.update(ascii(inner), 0, 32)
    md.update(Array[Byte](1, 2, 3, 4))
    val outer = md.digest()
    assertEquals(
      hex(outer),
      hex(
        MessageDigest
          .getInstance("MD5")
          .digest(ascii(inner) ++ Array[Byte](1, 2, 3, 4))
      )
    )
  }

  test("digest into a buffer") {
    val md = MessageDigest.getInstance("SHA-1")
    md.update(ascii("abc"))
    val out = new Array[Byte](25)
    assertEquals(md.digest(out, 5, 20), 20)
    assertEquals(
      hex(out.drop(5)),
      "a9993e364706816aba3e25717850c26c9cd0d89d"
    )
    intercept[java.security.DigestException] {
      md.digest(new Array[Byte](25), 0, 19)
    }
    intercept[IllegalArgumentException] {
      md.digest(new Array[Byte](10), 0, 20)
    }
  }

  test("clone copies the in-progress state independently") {
    val md = MessageDigest.getInstance("SHA-256")
    md.update(ascii("ab"))
    val copy = md.clone().asInstanceOf[MessageDigest]
    md.update(ascii("c"))
    copy.update(ascii("c"))
    val expected =
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    assertEquals(hex(md.digest()), expected)
    assertEquals(hex(copy.digest()), expected)
  }

  test("isEqual") {
    assert(MessageDigest.isEqual(Array[Byte](1, 2), Array[Byte](1, 2)))
    assert(!MessageDigest.isEqual(Array[Byte](1, 2), Array[Byte](1, 3)))
    assert(!MessageDigest.isEqual(Array[Byte](1, 2), Array[Byte](1, 2, 3)))
    assert(!MessageDigest.isEqual(Array[Byte](1, 2, 3), Array[Byte](1, 2)))
    assert(!MessageDigest.isEqual(Array[Byte](1), null))
    assert(MessageDigest.isEqual(null, null))
    assert(MessageDigest.isEqual(Array[Byte](), Array[Byte]()))
  }

  test("unknown digest throws NoSuchAlgorithmException") {
    val e = intercept[NoSuchAlgorithmException] {
      MessageDigest.getInstance("nope")
    }
    assertEquals(e.getMessage, "nope MessageDigest not available")
    intercept[NullPointerException](MessageDigest.getInstance(null))
    intercept[NoSuchProviderException] {
      MessageDigest.getInstance("MD5", "BC")
    }
    assertEquals(
      hex(MessageDigest.getInstance("MD5", "SUN").digest(ascii("abc"))),
      "900150983cd24fb0d6963f7d28e17f72"
    )
  }

  // ---- Mac ----

  private def hmacHex(alg: String, key: Array[Byte], data: Array[Byte]) = {
    val mac = Mac.getInstance(alg)
    mac.init(new SecretKeySpec(key, alg))
    hex(mac.doFinal(data))
  }

  test("HMAC-SHA-256 RFC 4231 test case 1") {
    assertEquals(
      hmacHex("HmacSHA256", Array.fill[Byte](20)(0x0b), ascii("Hi There")),
      "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7"
    )
  }

  test("HMAC-SHA-256 RFC 4231 test case 2") {
    assertEquals(
      hmacHex(
        "HmacSHA256",
        ascii("Jefe"),
        ascii("what do ya want for nothing?")
      ),
      "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"
    )
  }

  test("HMAC-SHA-512 RFC 4231 test case 2") {
    assertEquals(
      hmacHex(
        "HmacSHA512",
        ascii("Jefe"),
        ascii("what do ya want for nothing?")
      ),
      "164b7a7bfcf819e2e395fbe73b56e0a387bd64222e831fd610270cd7ea250554" +
        "9758bf75c05a994a6d034f65f8f0e6fdcaeab1a34d4a6b4b636e070a38bce737"
    )
  }

  test("HMAC-SHA-1 RFC 2202 test case 2") {
    assertEquals(
      hmacHex("hmacsha1", ascii("Jefe"), ascii("what do ya want for nothing?")),
      "effcdf6ae5eb2fa2d27416d5f184df9c259a7c79"
    )
  }

  test("Mac streaming, doFinal reset, reset and clone") {
    val mac = Mac.getInstance("HmacSHA256")
    assertEquals(mac.getMacLength(), 32)
    assertEquals(mac.getAlgorithm(), "HmacSHA256")
    mac.init(new SecretKeySpec(ascii("Jefe"), "HmacSHA256"))
    val expected =
      "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"
    val msg = ascii("what do ya want for nothing?")

    mac.update(msg, 0, 4)
    mac.update(msg(4))
    mac.update(ByteBuffer.wrap(msg, 5, 10))
    val clone = mac.clone().asInstanceOf[Mac]
    mac.update(java.util.Arrays.copyOfRange(msg, 15, msg.length))
    assertEquals(hex(mac.doFinal()), expected)

    // doFinal reset the MAC to the initialized state, key retained
    assertEquals(hex(mac.doFinal(msg)), expected)

    mac.update(ascii("garbage"))
    mac.reset()
    val out = new Array[Byte](40)
    mac.update(msg)
    mac.doFinal(out, 8)
    assertEquals(hex(out.slice(8, 40)), expected)
    intercept[ShortBufferException](mac.doFinal(new Array[Byte](31), 0))

    clone.update(java.util.Arrays.copyOfRange(msg, 15, msg.length))
    assertEquals(hex(clone.doFinal()), expected)
  }

  test("Mac errors") {
    val e = intercept[NoSuchAlgorithmException](Mac.getInstance("HmacNope"))
    assertEquals(e.getMessage, "Algorithm HmacNope not available")
    val mac = Mac.getInstance("HmacSHA256")
    intercept[IllegalStateException](mac.update(1.toByte))
    intercept[IllegalStateException](mac.doFinal())
    intercept[InvalidKeyException](mac.init(null))
  }

  // ---- SecretKeyFactory (PBKDF2) ----

  private def pbkdf2Hex(
      alg: String,
      password: String,
      salt: String,
      c: Int,
      dkLen: Int
  ): String = {
    val spec = new PBEKeySpec(password.toCharArray, ascii(salt), c, dkLen * 8)
    val key = SecretKeyFactory.getInstance(alg).generateSecret(spec)
    spec.clearPassword()
    hex(key.getEncoded())
  }

  test("PBKDF2-HMAC-SHA256 vectors") {
    assertEquals(
      pbkdf2Hex("PBKDF2WithHmacSHA256", "password", "salt", 1, 32),
      "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b"
    )
    assertEquals(
      pbkdf2Hex("PBKDF2WithHmacSHA256", "password", "salt", 2, 32),
      "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43"
    )
    assertEquals(
      pbkdf2Hex("PBKDF2WithHmacSHA256", "password", "salt", 4096, 32),
      "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a"
    )
  }

  test("PBKDF2-HMAC-SHA1 RFC 6070 vectors") {
    assertEquals(
      pbkdf2Hex("PBKDF2WithHmacSHA1", "password", "salt", 1, 20),
      "0c60c80f961f0e71f3a9b524af6012062fe037a6"
    )
    assertEquals(
      pbkdf2Hex("pbkdf2withhmacsha1", "password", "salt", 4096, 20),
      "4b007901b765489abead49d926f721d065a429c1"
    )
  }

  test("PBKDF2 key metadata and spec validation") {
    val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    assertEquals(skf.getAlgorithm(), "PBKDF2WithHmacSHA256")
    val spec = new PBEKeySpec("pw".toCharArray, ascii("salt"), 2, 256)
    val key = skf.generateSecret(spec)
    assertEquals(key.getAlgorithm(), "PBKDF2WithHmacSHA256")
    assertEquals(key.getFormat(), "RAW")
    val pbe = key.asInstanceOf[PBEKey]
    assertEquals(new String(pbe.getPassword()), "pw")
    assertEquals(hex(pbe.getSalt()), hex(ascii("salt")))
    assertEquals(pbe.getIterationCount(), 2)

    spec.clearPassword()
    intercept[IllegalStateException](spec.getPassword())

    intercept[InvalidKeySpecException] {
      skf.generateSecret(new PBEKeySpec("pw".toCharArray))
    }
    intercept[InvalidKeySpecException] {
      skf.generateSecret(new PBEKeySpec("pw".toCharArray, ascii("s"), 1))
    }
    intercept[NullPointerException](new PBEKeySpec(Array('a'), null, 1, 8))
    intercept[IllegalArgumentException](
      new PBEKeySpec(Array('a'), Array[Byte](), 1, 8)
    )
    intercept[IllegalArgumentException](
      new PBEKeySpec(Array('a'), Array[Byte](1), 0, 8)
    )
    intercept[IllegalArgumentException](
      new PBEKeySpec(Array('a'), Array[Byte](1), 1, 0)
    )

    val e =
      intercept[NoSuchAlgorithmException](SecretKeyFactory.getInstance("nope"))
    assertEquals(e.getMessage, "nope SecretKeyFactory not available")
  }

  // ---- SecretKeySpec ----

  test("SecretKeySpec") {
    val k = new SecretKeySpec(Array[Byte](0, 1, 2, 3, 4), 1, 3, "HmacSHA256")
    assertEquals(hex(k.getEncoded()), "010203")
    assertEquals(k.getFormat(), "RAW")
    assertEquals(k, new SecretKeySpec(Array[Byte](1, 2, 3), "hmacsha256"))
    assertEquals(
      k.hashCode(),
      new SecretKeySpec(Array[Byte](1, 2, 3), "hmacsha256").hashCode()
    )
    intercept[IllegalArgumentException](new SecretKeySpec(Array[Byte](), "x"))
    intercept[IllegalArgumentException](new SecretKeySpec(null, "x"))
  }

  // ---- SecureRandom ----

  test("SecureRandom produces non-identical outputs") {
    val r = new SecureRandom()
    assertEquals(r.getAlgorithm(), "NativePRNG")
    val a = new Array[Byte](32)
    val b = new Array[Byte](32)
    r.nextBytes(a)
    r.nextBytes(b)
    assert(!java.util.Arrays.equals(a, b))
    assert(!java.util.Arrays.equals(a, new Array[Byte](32)))

    val other = new SecureRandom()
    val c = new Array[Byte](32)
    other.nextBytes(c)
    assert(!java.util.Arrays.equals(a, c))

    // nextInt(bound) as ScramFunctions.nonce uses it
    val ints = Seq.fill(200)(r.nextInt(0x7e - 0x21 + 1) + 0x21)
    assert(ints.forall(i => i >= 0x21 && i <= 0x7e))
    assert(ints.distinct.size > 10)

    // seeding supplements, it never makes the output deterministic
    val s1 = new SecureRandom(Array[Byte](1, 2, 3))
    val s2 = new SecureRandom(Array[Byte](1, 2, 3))
    assertNotEquals(s1.nextLong(), s2.nextLong())

    assertEquals(r.generateSeed(7).length, 7)
  }

  test("SecureRandom.getInstance") {
    assertEquals(
      SecureRandom.getInstance("sha1prng").getAlgorithm(),
      "sha1prng"
    )
    assertEquals(
      SecureRandom.getInstance("NativePRNG", "SUN").getAlgorithm(),
      "NativePRNG"
    )
    intercept[NoSuchAlgorithmException](SecureRandom.getInstance("nope"))
    intercept[NoSuchProviderException](
      SecureRandom.getInstance("NativePRNG", "nope")
    )
    intercept[IllegalArgumentException](
      SecureRandom.getInstance("NativePRNG", "")
    )
  }
}
