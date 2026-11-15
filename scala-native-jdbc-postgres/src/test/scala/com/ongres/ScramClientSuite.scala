/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package com.ongres

import java.util.Arrays
import java.util.Base64

import com.ongres.scram.client.ScramClient
import com.ongres.scram.common.ScramFunctions
import com.ongres.scram.common.ScramMechanism
import com.ongres.scram.common.StringPreparation
import com.ongres.scram.common.exception.ScramInvalidServerSignatureException
import com.ongres.scram.common.exception.ScramParseException
import com.ongres.scram.common.exception.ScramServerErrorException

/** SCRAM-SHA-256 client exchange over the ported OnGres scram-client, checked
  * against the RFC 7677 section 3 test vector.
  */
class ScramClientSuite extends munit.FunSuite {

  private val ClientNonce = "rOprNGfwEbeRWgbNEkqO"
  private val ServerFirst =
    "r=rOprNGfwEbeRWgbNEkqO%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0,s=W22ZaJ0SNY7soEsUEjb6gQ==,i=4096"
  private val ClientFinal =
    "c=biws,r=rOprNGfwEbeRWgbNEkqO%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0," +
      "p=dHzbZapWIk4jUhN+Ute9ytag9zjfMHgsqmmiz7AndVQ="
  private val ServerFinal = "v=6rriTRBi23WpRR/wtup+mMhUZUn/dB5nLTJRsjl95G4="

  private def client(): ScramClient = {
    ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256"))
      .username("user")
      .password("pencil".toCharArray())
      .nonceSupplier(() => ClientNonce)
      .build()
  }

  test("RFC 7677 SCRAM-SHA-256 exchange") {
    val c = client()
    assertEquals(c.getScramMechanism(), ScramMechanism.SCRAM_SHA_256)
    assertEquals(
      c.clientFirstMessage().toString,
      "n,,n=user,r=rOprNGfwEbeRWgbNEkqO"
    )
    val sfm = c.serverFirstMessage(ServerFirst)
    assertEquals(sfm.getIterationCount(), 4096)
    assertEquals(sfm.getSalt(), "W22ZaJ0SNY7soEsUEjb6gQ==")
    assertEquals(sfm.getServerNonce(), "%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0")
    assertEquals(c.clientFinalMessage().toString, ClientFinal)
    val fin = c.serverFinalMessage(ServerFinal)
    assert(!fin.isError())
    assertEquals(
      Base64.getEncoder().encodeToString(fin.getVerifier()),
      "6rriTRBi23WpRR/wtup+mMhUZUn/dB5nLTJRsjl95G4="
    )
  }

  test("RFC 7677 exchange with PostgreSQL string preparation") {
    val c = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256"))
      .username("user")
      .password("pencil".toCharArray())
      .stringPreparation(StringPreparation.POSTGRESQL_PREPARATION)
      .nonceSupplier(() => ClientNonce)
      .build()
    c.clientFirstMessage()
    c.serverFirstMessage(ServerFirst)
    assertEquals(c.clientFinalMessage().toString, ClientFinal)
    c.serverFinalMessage(ServerFinal)
  }

  test("RFC 7677 exchange from salted password and from client/server keys") {
    val salt = Base64.getDecoder().decode("W22ZaJ0SNY7soEsUEjb6gQ==")
    val salted = ScramFunctions.saltedPassword(
      ScramMechanism.SCRAM_SHA_256,
      StringPreparation.SASL_PREPARATION,
      "pencil".toCharArray(),
      salt,
      4096
    )
    val c1 = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256"))
      .username("user")
      .saltedPassword(salted)
      .nonceSupplier(() => ClientNonce)
      .build()
    c1.clientFirstMessage()
    c1.serverFirstMessage(ServerFirst)
    assertEquals(c1.clientFinalMessage().toString, ClientFinal)
    c1.serverFinalMessage(ServerFinal)

    val c2 = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256"))
      .username("user")
      .clientAndServerKey(
        ScramFunctions.clientKey(ScramMechanism.SCRAM_SHA_256, salted),
        ScramFunctions.serverKey(ScramMechanism.SCRAM_SHA_256, salted)
      )
      .nonceSupplier(() => ClientNonce)
      .build()
    c2.clientFirstMessage()
    c2.serverFirstMessage(ServerFirst)
    assertEquals(c2.clientFinalMessage().toString, ClientFinal)
    c2.serverFinalMessage(ServerFinal)
  }

  test("invalid server signature is rejected") {
    val c = client()
    c.clientFirstMessage()
    c.serverFirstMessage(ServerFirst)
    c.clientFinalMessage()
    val e = intercept[ScramInvalidServerSignatureException](
      c.serverFinalMessage("v=AAAATRBi23WpRR/wtup+mMhUZUn/dB5nLTJRsjl95G4=")
    )
    assertEquals(e.getMessage, "Invalid SCRAM server signature")
  }

  test("server error in server-final-message") {
    val c = client()
    c.clientFirstMessage()
    c.serverFirstMessage(ServerFirst)
    c.clientFinalMessage()
    val e = intercept[ScramServerErrorException](
      c.serverFinalMessage("e=invalid-proof")
    )
    assertEquals(e.getServerError(), "invalid-proof")
    assertEquals(e.getMessage, "The client-provided proof is invalid")
  }

  test("message flow state is enforced") {
    val c = client()
    val e = intercept[IllegalStateException](c.clientFinalMessage())
    assertEquals(
      e.getMessage,
      "Invalid state for processing client final message"
    )
    c.clientFirstMessage()
    intercept[IllegalStateException](c.clientFirstMessage())
  }

  test("mechanism negotiation") {
    assertEquals(
      ScramMechanism.byName("SCRAM-SHA-256"),
      ScramMechanism.SCRAM_SHA_256
    )
    assertEquals(ScramMechanism.byName("SCRAM-FOO"), null)
    assert(ScramMechanism.supportedMechanisms().contains("SCRAM-SHA-256"))
    // channel binding requested but only the bare mechanism advertised -> "y" flag
    val c = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-1", "SCRAM-SHA-256"))
      .username("user")
      .password("pencil".toCharArray())
      .channelBinding("tls-server-end-point", Array[Byte](1, 2, 3))
      .nonceSupplier(() => ClientNonce)
      .build()
    assertEquals(c.getScramMechanism(), ScramMechanism.SCRAM_SHA_256)
    assertEquals(
      c.clientFirstMessage().toString,
      "y,,n=user,r=rOprNGfwEbeRWgbNEkqO"
    )
    val e = intercept[IllegalArgumentException](
      ScramClient
        .builder()
        .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256-PLUS"))
        .username("user")
        .password("pencil".toCharArray())
        .build()
    )
    assertEquals(e.getMessage, "A non-PLUS mechanism was not advertised")
  }

  test("default nonce generation") {
    val c = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256"))
      .username("user")
      .password("pencil".toCharArray())
      .build()
    val first = c.clientFirstMessage()
    assertEquals(first.getClientNonce().length, 24)
    assert(!first.getClientNonce().contains(","))
  }

  test("username escaping") {
    val c = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256"))
      .username("a,b=c")
      .password("pencil".toCharArray())
      .nonceSupplier(() => ClientNonce)
      .build()
    assertEquals(c.clientFirstMessage().getUsername(), "a=2Cb=3Dc")
  }

  test("RFC 5802 SCRAM-SHA-1 exchange") {
    val nonce = "fyko+d2lbbFgONRv9qkxdawL"
    val c = ScramClient
      .builder()
      .advertisedMechanisms(Arrays.asList("SCRAM-SHA-1"))
      .username("user")
      .password("pencil".toCharArray())
      .nonceSupplier(() => nonce)
      .build()
    assertEquals(c.getScramMechanism(), ScramMechanism.SCRAM_SHA_1)
    assertEquals(c.clientFirstMessage().toString, "n,,n=user,r=" + nonce)
    c.serverFirstMessage(
      "r=fyko+d2lbbFgONRv9qkxdawL3rfcNHYJY1ZVvWVs7j,s=QSXCR+Q6sek8bf92,i=4096"
    )
    assertEquals(
      c.clientFinalMessage().toString,
      "c=biws,r=fyko+d2lbbFgONRv9qkxdawL3rfcNHYJY1ZVvWVs7j," +
        "p=v0X8v3Bz2T0CJGbJQyF0X+HI4Ts="
    )
    assert(!c.serverFinalMessage("v=rmF9pqV8S7suAoZWja4dJRkFsKQ=").isError())
  }

  test("PLUS mechanism with tls-server-end-point channel binding") {
    val data = Array[Byte](1, 2, 3, -1)
    val c = ScramClient
      .builder()
      .advertisedMechanisms(
        Arrays.asList("SCRAM-SHA-256", "SCRAM-SHA-256-PLUS")
      )
      .username("user")
      .password("pencil".toCharArray())
      .channelBinding("tls-server-end-point", data)
      .nonceSupplier(() => ClientNonce)
      .build()
    assertEquals(c.getScramMechanism(), ScramMechanism.SCRAM_SHA_256_PLUS)
    assertEquals(
      c.clientFirstMessage().toString,
      "p=tls-server-end-point,,n=user,r=" + ClientNonce
    )
    c.serverFirstMessage(ServerFirst)
    val header = "p=tls-server-end-point,,".getBytes("UTF-8")
    val expected =
      Base64.getEncoder().encodeToString(header ++ data)
    assert(
      c.clientFinalMessage().toString.startsWith("c=" + expected + ",r="),
      c.clientFinalMessage().toString
    )
  }

  test("server-first-message parse errors") {
    def started(): ScramClient = { val c = client(); c.clientFirstMessage(); c }
    val e1 = intercept[ScramParseException](
      started().serverFirstMessage("r=XXXX,s=W22ZaJ0SNY7soEsUEjb6gQ==,i=4096")
    )
    assertEquals(e1.getMessage, "parsed nonce does not start with client nonce")
    val e2 = intercept[ScramParseException](
      started().serverFirstMessage(
        "s=W22ZaJ0SNY7soEsUEjb6gQ==,r=rOprNGfwEbeRWgbNEkqO1,i=4096"
      )
    )
    assertEquals(
      e2.getMessage,
      "nonce must be the 1st element of the server-first-message"
    )
    val e3 = intercept[ScramParseException](
      started().serverFirstMessage(
        "r=rOprNGfwEbeRWgbNEkqO1,s=W22ZaJ0SNY7soEsUEjb6gQ==,i=abc"
      )
    )
    assertEquals(e3.getMessage, "invalid iteration")
  }

  test("verifyClientProof accepts the RFC 7677 proof") {
    val salt = Base64.getDecoder().decode("W22ZaJ0SNY7soEsUEjb6gQ==")
    val salted = ScramFunctions.saltedPassword(
      ScramMechanism.SCRAM_SHA_256,
      StringPreparation.SASL_PREPARATION,
      "pencil".toCharArray(),
      salt,
      4096
    )
    val storedKey = ScramFunctions.storedKey(
      ScramMechanism.SCRAM_SHA_256,
      ScramFunctions.clientKey(ScramMechanism.SCRAM_SHA_256, salted)
    )
    val authMessage = "n=user,r=" + ClientNonce + "," + ServerFirst + "," +
      "c=biws,r=rOprNGfwEbeRWgbNEkqO%hvYDpWUa2RaTCAfuxFIlj)hNlF$k0"
    val proof = Base64
      .getDecoder()
      .decode("dHzbZapWIk4jUhN+Ute9ytag9zjfMHgsqmmiz7AndVQ=")
    assert(
      ScramFunctions.verifyClientProof(
        ScramMechanism.SCRAM_SHA_256,
        proof,
        storedKey,
        authMessage
      )
    )
    proof(0) = (proof(0) ^ 1).toByte
    assert(
      !ScramFunctions.verifyClientProof(
        ScramMechanism.SCRAM_SHA_256,
        proof,
        storedKey,
        authMessage
      )
    )
  }

}
