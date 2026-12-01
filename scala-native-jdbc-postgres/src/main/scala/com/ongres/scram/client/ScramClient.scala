/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.scram.client

import java.security.NoSuchAlgorithmException
import java.security.NoSuchProviderException
import java.security.SecureRandom
import java.util.Arrays
import java.util.Collection
import java.util.function.Supplier

import com.ongres.scram.client.MessageFlow.Stage
import com.ongres.scram.common.ClientFinalMessage
import com.ongres.scram.common.ClientFirstMessage
import com.ongres.scram.common.Gs2CbindFlag
import com.ongres.scram.common.ScramFunctions
import com.ongres.scram.common.ScramMechanism
import com.ongres.scram.common.ServerFinalMessage
import com.ongres.scram.common.ServerFirstMessage
import com.ongres.scram.common.StringPreparation
import com.ongres.scram.common.exception.ScramInvalidServerSignatureException
import com.ongres.scram.common.exception.ScramParseException
import com.ongres.scram.common.exception.ScramServerErrorException
import com.ongres.scram.common.util.Preconditions.checkArgument
import com.ongres.scram.common.util.Preconditions.checkNotEmpty
import com.ongres.scram.common.util.Preconditions.checkNotNull
import com.ongres.scram.common.util.Preconditions.gt0

/** A class that represents a SCRAM client. Use this class to perform a SCRAM
  * negotiation with a SCRAM server. This class performs an authentication
  * execution for a given user, and has state related to it. Thus, it cannot be
  * shared across users or authentication executions.
  *
  * <p>Example of usage:
  *
  * {{{
  * ScramClient scramClient = ScramClient.builder()
  *     .advertisedMechanisms(Arrays.asList("SCRAM-SHA-256", "SCRAM-SHA-256-PLUS"))
  *     .username("user")
  *     .password("pencil".toCharArray())
  *     .channelBinding("tls-server-end-point", channelBindingData) // client supports channel binding
  *     .build();
  *
  *   // The build() call negotiates the SCRAM mechanism to be used. In this example,
  *   // since the server advertise support for the SCRAM-SHA-256-PLUS mechanism,
  *   // and the builder is set with the channel binding type and data, the constructed
  *   // scramClient will use the "SCRAM-SHA-256-PLUS" mechanism for authentication.
  *
  * // Send the client-first-message ("p=...,,n=...,r=...")
  * ClientFirstMessage clientFirstMsg = scramClient.clientFirstMessage();
  * ...
  * // Receive the server-first-message
  * ServerFirstMessage serverFirstMsg = scramClient.serverFirstMessage("r=...,s=...,i=...");
  * ...
  * // Send the client-final-message ("c=...,r=...,p=...")
  * ClientFinalMessage clientFinalMsg = scramClient.clientFinalMessage();
  * ...
  * // Receive the server-final-message, throw an ScramException on error
  * ServerFinalMessage serverFinalMsg = scramClient.serverFinalMessage("v=...");
  * }}}
  *
  * <p>Commonly, a protocol will specify that the server advertises supported
  * and available mechanisms to the client via some facility provided by the
  * protocol, and the client will then select the "best" mechanism from this
  * list that it supports and finds suitable.
  *
  * <p>When building the ScramClient, it provides mechanism negotiation based on
  * parameters, if channel binding is missing the client will use {@code "n"} as
  * gs2-cbind-flag, if the channel binding is set, but the mechanisms send by
  * the server do not advertise the {@code -PLUS} version, it will use
  * {@code "y"} as gs2-cbind-flag, when both client and server support channel
  * binding, it will use {@code "p=" cb-name} as gs2-cbind-flag.
  *
  * @see
  *   <a href="https://www.rfc-editor.org/rfc/rfc5802.html">RFC-5802: Salted
  *   Challenge Response Authentication Mechanism (SCRAM) SASL and GSS-API
  *   Mechanisms</a>
  * @see
  *   <a href="https://www.rfc-editor.org/rfc/rfc7677.html">RFC-7677:
  *   SCRAM-SHA-256 and SCRAM-SHA-256-PLUS Simple Authentication and Security
  *   Layer (SASL) Mechanisms</a>
  *
  * @constructor
  *   Constructs a SCRAM client, to perform an authentication for a given user.
  *   This class can not be instantiated directly, use a {@link #builder()} is
  *   used instead.
  * @param builder
  *   The Builder used to initialize this client
  */
final class ScramClient private (builder: ScramClient.Builder)
    extends MessageFlow {

  private val scramMechanism: ScramMechanism = builder.selectedScramMechanism
  private val channelBinding: Gs2CbindFlag = builder.channelBinding
  private val stringPreparation: StringPreparation = builder.stringPreparation
  private val username: String = builder.username
  private val password: Array[Char] =
    if (builder.password != null) builder.password.clone() else null
  private val saltedPassword: Array[Byte] = builder.saltedPassword
  private val clientKey: Array[Byte] = builder.clientKey
  private val serverKey: Array[Byte] = builder.serverKey
  private val cbindType: String = builder.cbindType
  private val cbindData: Array[Byte] = builder.cbindData
  private val authzid: String = builder.authzid
  private val nonce: String = builder.nonce

  private var currentState: Stage = Stage.NONE
  // Java field `clientFirstMessage`; renamed because Scala cannot have a field and a method
  // (`clientFirstMessage()`) with the same name in one class.
  private var clientFirstMessageField: ClientFirstMessage = null

  private var serverFirstProcessor: ServerFirstProcessor = null

  private var clientFinalProcessor: ClientFinalProcessor = null

  /** Returns the scram mechanism negotiated by this SASL client.
    *
    * @return
    *   the SCRAM mechanims selected during the negotiation
    */
  def getScramMechanism(): ScramMechanism = {
    scramMechanism
  }

  /** Returns the text representation of a SCRAM {@code client-first-message}.
    *
    * @apiNote
    *   should be the initial call and can be called only once
    * @return
    *   The {@code client-first-message}
    */
  override def clientFirstMessage(): ClientFirstMessage = {
    if (currentState != Stage.NONE) {
      throw new IllegalStateException(
        "Invalid state for processing client first message"
      )
    }
    this.clientFirstMessageField = new ClientFirstMessage(
      channelBinding,
      cbindType,
      authzid,
      username,
      nonce
    )
    this.currentState = Stage.CLIENT_FIRST
    clientFirstMessageField
  }

  /** Process the {@code server-first-message}, from its String representation.
    *
    * @apiNote
    *   should be called after {@link #clientFirstMessage()} and can be called
    *   only once
    * @param serverFirstMessage
    *   The {@code server-first-message}
    * @throws ScramParseException
    *   If the message is not a valid server-first-message
    * @throws IllegalArgumentException
    *   If the message is null or empty
    */
  @throws[ScramParseException]
  override def serverFirstMessage(
      serverFirstMessage: String
  ): ServerFirstMessage = {
    if (currentState != Stage.CLIENT_FIRST) {
      throw new IllegalStateException(
        "Invalid state for processing server first message"
      )
    }
    checkNotEmpty(serverFirstMessage, "serverFirstMessage")
    this.serverFirstProcessor = new ServerFirstProcessor(
      scramMechanism,
      stringPreparation,
      serverFirstMessage,
      nonce,
      clientFirstMessageField
    )
    this.currentState = Stage.SERVER_FIRST
    serverFirstProcessor.getServerFirstMessage()
  }

  /** Returns the text representation of a SCRAM {@code client-final-message}.
    *
    * @apiNote
    *   should be called after {@link #serverFirstMessage(String)} and can be
    *   called only once
    * @return
    *   The {@code client-final-message}
    */
  override def clientFinalMessage(): ClientFinalMessage = {
    if (currentState != Stage.SERVER_FIRST || serverFirstProcessor == null) {
      throw new IllegalStateException(
        "Invalid state for processing client final message"
      )
    }
    if (password != null) {
      this.clientFinalProcessor =
        serverFirstProcessor.clientFinalProcessor(password)
      Arrays.fill(password, 0.toChar) // clear password after use
    } else if (saltedPassword != null) {
      this.clientFinalProcessor =
        serverFirstProcessor.clientFinalProcessor(saltedPassword)
    } else if (clientKey != null && serverKey != null) {
      this.clientFinalProcessor =
        serverFirstProcessor.clientFinalProcessor(clientKey, serverKey)
    }
    val clientFinalMessage = clientFinalProcessor.clientFinalMessage(cbindData)
    this.currentState = Stage.CLIENT_FINAL
    clientFinalMessage
  }

  /** Process and verify the {@code server-final-message}, from its String
    * representation.
    *
    * @apiNote
    *   should be called after {@link #clientFinalMessage()} and can be called
    *   only once
    * @param serverFinalMessage
    *   The {@code server-final-message}
    * @throws ScramParseException
    *   If the message is not a valid
    * @throws ScramServerErrorException
    *   If the message is an error
    * @throws ScramInvalidServerSignatureException
    *   If the verification fails
    * @throws IllegalArgumentException
    *   If the message is null or empty
    */
  @throws[ScramParseException]
  @throws[ScramServerErrorException]
  @throws[ScramInvalidServerSignatureException]
  override def serverFinalMessage(
      serverFinalMessage: String
  ): ServerFinalMessage = {
    if (currentState != Stage.CLIENT_FINAL || clientFinalProcessor == null) {
      throw new IllegalStateException(
        "Invalid state for processing server final message"
      )
    }
    val receiveServerFinalMessage =
      clientFinalProcessor.receiveServerFinalMessage(serverFinalMessage)
    this.currentState = Stage.SERVER_FINAL
    receiveServerFinalMessage
  }

}

object ScramClient {

  /** Creates a builder for {@link ScramClient ScramClient} instances.
    *
    * @return
    *   Builder instance to contruct a {@link ScramClient ScramClient}
    */
  def builder(): MechanismsBuildStage = {
    new Builder()
  }

  /** Builder stage for the advertised mechanisms.
    */
  trait MechanismsBuildStage {

    /** List of the advertised mechanisms that will be negotiated between the
      * server and the client.
      *
      * @param scramMechanisms
      *   list with the IANA-registered mechanism name of this SASL client
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def advertisedMechanisms(
        scramMechanisms: Collection[String]
    ): UsernameBuildStage
  }

  /** Builder stage for the required username.
    */
  trait UsernameBuildStage {

    /** Sets the username.
      *
      * @param username
      *   the required username
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def username(username: String): PasswordBuildStage
  }

  /** Builder stage for the password (or a ClientKey/ServerKey, or
    * SaltedPassword).
    */
  trait PasswordBuildStage {

    /** Sets the password.
      *
      * @param password
      *   the required password
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def password(password: Array[Char]): FinalBuildStage

    /** Sets the SaltedPassword.
      *
      * @param saltedPassword
      *   the required SaltedPassword
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def saltedPassword(saltedPassword: Array[Byte]): FinalBuildStage

    /** Sets the ClientKey/ServerKey.
      *
      * @param clientKey
      *   the required ClientKey
      * @param serverKey
      *   the required ServerKey
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def clientAndServerKey(
        clientKey: Array[Byte],
        serverKey: Array[Byte]
    ): FinalBuildStage
  }

  /** Builder stage for the optional atributes and the final build() call.
    */
  trait FinalBuildStage {

    /** If the client supports channel binding negotiation, this method sets the
      * type and data used for channel binding.
      *
      * @apiNote
      *   If {@code cbindType} or {@code cbindData} are null, sets the
      *   gs2-cbind-flag to 'n' and does not use channel binding.
      *
      * @param cbindType
      *   channel bynding type name
      * @param cbindData
      *   channel binding data
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def channelBinding(
        cbindType: String,
        cbindData: Array[Byte]
    ): FinalBuildStage

    /** Sets the StringPreparation, is recommended to leave the default
      * SASL_PREPARATION.
      *
      * @param stringPreparation
      *   type of string preparation normalization
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def stringPreparation(stringPreparation: StringPreparation): FinalBuildStage

    /** Sets the authzid.
      *
      * @param authzid
      *   the optional authorization id
      * @return
      *   {@code this} builder for use in a chained invocation
      */
    def authzid(authzid: String): FinalBuildStage

    /** Sets a non-default length for the nonce generation.
      *
      * <p>The default value is 24. This call overwrites the length used for the
      * client nonce.
      *
      * @param length
      *   The length of the nonce. Must be positive and greater than 0
      * @return
      *   {@code this} builder for use in a chained invocation
      * @throws IllegalArgumentException
      *   If length is less than 1
      */
    def nonceLength(length: Int): FinalBuildStage

    /** The client will use a default nonce generator, unless an external one is
      * provided by this method.
      *
      * @apiNote
      *   you should rely on the default randomly generated nonce instead of
      *   this, this call exists mostly for testing with a predefined nonce
      * @param nonceSupplier
      *   A supplier of valid nonce Strings. Please note that according to the
      *   <a href="https://tools.ietf.org/html/rfc5802#section-7">SCRAM RFC</a>
      *   only ASCII printable characters (except the comma, ',') are permitted
      *   on a nonce. Length is not limited.
      * @return
      *   {@code this} builder for use in a chained invocation
      * @throws IllegalArgumentException
      *   If nonceSupplier is null
      */
    def nonceSupplier(nonceSupplier: Supplier[String]): FinalBuildStage

    /** Selects a non-default SecureRandom instance, based on the given
      * algorithm and optionally provider. This SecureRandom instance will be
      * used to generate secure random values, like the ones required to
      * generate the nonce. Algorithm and provider names are those supported by
      * the {@link SecureRandom} class.
      *
      * @param algorithm
      *   The name of the algorithm to use
      * @param provider
      *   The name of the provider of SecureRandom. Might be null
      * @return
      *   {@code this} builder for use in a chained invocation
      * @throws IllegalArgumentException
      *   If algorithm is null, or either the algorithm or provider are not
      *   supported
      */
    def secureRandomAlgorithmProvider(
        algorithm: String,
        provider: String
    ): FinalBuildStage

    /** Returns the fully contructed ScramClient ready to start the message flow
      * with the server.
      *
      * @return
      *   ScramClient specific for the set of parameters
      * @throws IllegalArgumentException
      *   if any parameter set is invalid
      */
    def build(): ScramClient
  }

  /** Builds instances of type {@link ScramClient ScramClient}. Initialize
    * attributes and then invoke the {@link #build()} method to create an
    * instance.
    *
    * @apiNote
    *   {@code Builder} is not thread-safe and generally should not be stored in
    *   a field or collection, but instead used immediately to create instances.
    */
  private[client] final class Builder private[ScramClient] ()
      extends MechanismsBuildStage
      with UsernameBuildStage
      with PasswordBuildStage
      with FinalBuildStage {
    // called from ScramClient.builder()

    private[client] var selectedScramMechanism: ScramMechanism = null
    private[client] var scramMechanisms: Collection[String] = null
    private[client] var channelBinding: Gs2CbindFlag = Gs2CbindFlag.CLIENT_NOT
    private[client] var stringPreparation: StringPreparation =
      StringPreparation.SASL_PREPARATION
    private[client] var nonceLength: Int = 24
    private[client] var nonce: String = null
    private[client] var secureRandom: SecureRandom = null
    private[client] var username: String = null
    private[client] var password: Array[Char] = null
    private[client] var saltedPassword: Array[Byte] = null
    private[client] var clientKey: Array[Byte] = null
    private[client] var serverKey: Array[Byte] = null
    private[client] var cbindType: String = null
    private[client] var cbindData: Array[Byte] = null
    private[client] var authzid: String = null
    private[client] var nonceSupplier: Supplier[String] = null

    override def stringPreparation(
        stringPreparation: StringPreparation
    ): FinalBuildStage = {
      this.stringPreparation =
        checkNotNull(stringPreparation, "stringPreparation")
      this
    }

    override def channelBinding(
        cbindType: String,
        cbindData: Array[Byte]
    ): FinalBuildStage = {
      this.cbindType = cbindType
      this.cbindData = if (cbindData != null) cbindData.clone() else null
      this.channelBinding =
        if (
          cbindType != null && cbindData != null
          && !cbindType.isEmpty() && cbindData.length > 0
        ) {
          Gs2CbindFlag.CLIENT_YES_SERVER_NOT
        } else {
          Gs2CbindFlag.CLIENT_NOT
        }
      this
    }

    override def authzid(authzid: String): FinalBuildStage = {
      this.authzid = checkNotEmpty(authzid, "authzid")
      this
    }

    override def username(username: String): PasswordBuildStage = {
      this.username = checkNotEmpty(username, "username")
      this
    }

    override def password(password: Array[Char]): FinalBuildStage = {
      this.password = checkNotEmpty(password, "password")
      this
    }

    override def saltedPassword(
        saltedPassword: Array[Byte]
    ): FinalBuildStage = {
      this.saltedPassword = checkNotNull(saltedPassword, "saltedPassword")
      this
    }

    override def clientAndServerKey(
        clientKey: Array[Byte],
        serverKey: Array[Byte]
    ): FinalBuildStage = {
      this.clientKey = checkNotNull(clientKey, "clientKey")
      this.serverKey = checkNotNull(serverKey, "serverKey")
      this
    }

    override def advertisedMechanisms(
        scramMechanisms: Collection[String]
    ): UsernameBuildStage = {
      checkNotNull(scramMechanisms, "scramMechanisms")
      checkArgument(!scramMechanisms.isEmpty(), "scramMechanisms")
      this.scramMechanisms = scramMechanisms
      this
    }

    override def nonceLength(length: Int): FinalBuildStage = {
      this.nonceLength = gt0(length, "length")
      this
    }

    override def nonceSupplier(
        nonceSupplier: Supplier[String]
    ): FinalBuildStage = {
      this.nonceSupplier = checkNotNull(nonceSupplier, "nonceSupplier")
      this
    }

    override def secureRandomAlgorithmProvider(
        algorithm: String,
        provider: String
    ): FinalBuildStage = {
      try {
        this.secureRandom = if (null == provider) {
          SecureRandom.getInstance(algorithm)
        } else {
          SecureRandom.getInstance(algorithm, provider)
        }
      } catch {
        case ex: NoSuchAlgorithmException =>
          throw new IllegalArgumentException(
            "Invalid algorithm or provider",
            ex
          )
        case ex: NoSuchProviderException =>
          throw new IllegalArgumentException(
            "Invalid algorithm or provider",
            ex
          )
      }
      this
    }

    override def build(): ScramClient = {
      val random: SecureRandom =
        if (secureRandom != null) secureRandom else new SecureRandom()
      this.nonce = if (nonceSupplier != null) {
        nonceSupplier.get()
      } else {
        ScramFunctions.nonce(nonceLength, random)
      }
      this.selectedScramMechanism = mechanismNegotiation()
      new ScramClient(this)
    }

    private def mechanismNegotiation(): ScramMechanism = {
      val cbind = Builder.selectMechanism(scramMechanisms, true)
      val noncbind = Builder.selectMechanism(scramMechanisms, false)
      var mechanismNegotiaion = if (cbind != null) cbind else noncbind
      if (mechanismNegotiaion == null) {
        throw new IllegalArgumentException(
          "Either a bare or plus mechanism must be present"
        )
      }

      if (
        channelBinding == Gs2CbindFlag.CLIENT_YES_SERVER_NOT
        && mechanismNegotiaion.isPlus()
      ) {
        // Client and server supports channel binding
        this.channelBinding = Gs2CbindFlag.CHANNEL_BINDING_REQUIRED
      } else {
        // Client or server does not support channel binding
        if (noncbind == null) {
          throw new IllegalArgumentException(
            "A non-PLUS mechanism was not advertised"
          )
        }
        this.cbindType = null
        this.cbindData = null
        mechanismNegotiaion = noncbind
      }
      if (
        channelBinding == Gs2CbindFlag.CHANNEL_BINDING_REQUIRED
        && (cbindType == null || cbindData == null)
      ) {
        throw new IllegalArgumentException(
          "Channel Binding type and data are required"
        )
      }

      mechanismNegotiaion
    }

  }

  private[client] object Builder {

    /** This method classifies SCRAM mechanisms by two properties: whether they
      * support channel binding; and a priority, which is higher for safer
      * algorithms (like SHA-256 vs SHA-1).
      *
      * @param channelBinding
      *   True to select {@code -PLUS} mechanisms.
      * @param scramMechanisms
      *   The mechanisms supported by the other peer
      * @return
      *   The selected mechanism, or null if no mechanism matched
      */
    private def selectMechanism(
        scramMechanisms: Collection[String],
        channelBinding: Boolean
    ): ScramMechanism = {
      var selectedMechanism: ScramMechanism = null
      val it = scramMechanisms.iterator()
      while (it.hasNext()) {
        val mechanism = it.next()
        val candidateMechanism = ScramMechanism.byName(mechanism)
        if (
          candidateMechanism != null && candidateMechanism
            .isPlus() == channelBinding
          && (selectedMechanism == null
            || candidateMechanism.ordinal() > selectedMechanism.ordinal())
        ) {
          selectedMechanism = candidateMechanism
        }
      }
      selectedMechanism
    }

  }

}
