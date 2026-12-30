/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.gss.{GSSInputStream, GSSOutputStream}
import org.postgresql.util.{
  ByteStreamWriter,
  GT,
  HostSpec,
  PGPropertyMaxResultBufferParser,
  PSQLException,
  PSQLState
}
import org.postgresql.util.internal.{
  PgBufferedOutputStream,
  SourceStreamIOException
}

import org.ietf.jgss.{GSSContext, GSSException, MessageProp}

import java.io.{
  Closeable,
  EOFException,
  FilterOutputStream,
  Flushable,
  IOException,
  InputStream,
  OutputStream,
  Writer
}
import java.net.{
  InetAddress,
  InetSocketAddress,
  Socket,
  SocketException,
  SocketTimeoutException
}
import java.sql.SQLException

import javax.net.SocketFactory

import scala.compiletime.uninitialized
import scala.util.boundary
import scala.util.boundary.break

/** Wrapper around the raw connection to the server that implements some basic
  * primitives (reading/writing formatted data, doing string encoding, etc).
  *
  * <p>In general, instances of PGStream are not threadsafe; the caller must
  * ensure that only one thread at a time is accessing a particular PGStream
  * instance.</p>
  */
class PGStream private (
    private val socketFactory: SocketFactory,
    private val hostSpec: HostSpec,
    private val maxSendBufferSize: Int,
    @annotation.unused init: PGStream.Init.type
) extends Closeable
    with Flushable {

  private var connection: Socket = uninitialized
  private var pgInput: VisibleBufferedInputStream = uninitialized
  private var pgOutput: PgBufferedOutputStream = uninitialized
  private var protocolVersion: ProtocolVersion | Null = null

  def isGssEncrypted(): Boolean = gssEncrypted

  private[core] var gssEncrypted: Boolean = false

  @throws[GSSException]
  def setSecContext(secContext: GSSContext): Unit = {
    val messageProp = new MessageProp(0, true)
    pgInput = new VisibleBufferedInputStream(
      new GSSInputStream(pgInput, secContext, messageProp),
      8192
    )
    // See https://www.postgresql.org/docs/current/protocol-flow.html#PROTOCOL-FLOW-GSSAPI
    // Note that the server will only accept encrypted packets from the client which are less than
    // 16kB; gss_wrap_size_limit() should be used by the client to determine the size of
    // the unencrypted message which will fit within this limit and larger messages should be
    // broken up into multiple gss_wrap() calls
    // See https://github.com/postgres/postgres/blob/acecd6746cdc2df5ba8dcc2c2307c6560c7c2492/src/backend/libpq/be-secure-gssapi.c#L348
    // Backend includes "int4 messageSize" into 16384 limit, so we subtract 4.
    pgOutput =
      new GSSOutputStream(pgOutput, secContext, messageProp, 16384 - 4)
    gssEncrypted = true

  }

  private var nextStreamAvailableCheckTime: Long = 0L
  // This is a workaround for SSL sockets: sslInputStream.available() might return 0
  // so we perform "1ms reads" once in a while
  private var minStreamAvailableCheckDelay: Int = 1000

  private var encoding: Encoding = uninitialized
  private var encodingWriter: Writer = uninitialized

  private var maxResultBuffer: Long = -1
  private var resultBufferByteCount: Long = 0L

  private var maxRowSizeBytes: Int = -1

  /** Constructor: Connect to the PostgreSQL back end and return a stream
    * connection.
    *
    * @param socketFactory
    *   socket factory to use when creating sockets
    * @param hostSpec
    *   the host and port to connect to
    * @param timeout
    *   timeout in milliseconds, or 0 if no timeout set
    * @param maxSendBufferSize
    *   maximum amount of bytes buffered before sending to the backend
    * @throws IOException
    *   if an IOException occurs below it.
    */
  @throws[IOException]
  def this(
      socketFactory: SocketFactory,
      hostSpec: HostSpec,
      timeout: Int,
      maxSendBufferSize: Int
  ) = {
    this(socketFactory, hostSpec, maxSendBufferSize, PGStream.Init)

    val socket = createSocket(timeout)
    changeSocket(socket)
    setEncoding(Encoding.getJVMEncoding("UTF-8"))
  }

  /** Constructor: Connect to the PostgreSQL back end and return a stream
    * connection.
    *
    * @param socketFactory
    *   socket factory to use when creating sockets
    * @param hostSpec
    *   the host and port to connect to
    * @param timeout
    *   timeout in milliseconds, or 0 if no timeout set
    * @throws IOException
    *   if an IOException occurs below it.
    * @deprecated
    *   use {@link #PGStream(SocketFactory, org.postgresql.util.HostSpec, int,
    *   int)}
    */
  @deprecated
  @throws[IOException]
  def this(socketFactory: SocketFactory, hostSpec: HostSpec, timeout: Int) = {
    this(socketFactory, hostSpec, timeout, 8192)
  }

  @throws[IOException]
  def this(pgStream: PGStream, timeout: Int) = {
    this(
      pgStream.socketFactory,
      pgStream.hostSpec,
      pgStream.maxSendBufferSize,
      PGStream.Init
    )

    /*
    Some defaults
     */
    var sendBufferSize = 1024
    var receiveBufferSize = 1024
    var soTimeout = 0
    var keepAlive = false
    var tcpNoDelay = true

    /*
    Get the existing values before closing the stream
     */
    try {
      sendBufferSize = pgStream.getSocket().getSendBufferSize()
      receiveBufferSize = pgStream.getSocket().getReceiveBufferSize()
      soTimeout = pgStream.getSocket().getSoTimeout()
      keepAlive = pgStream.getSocket().getKeepAlive()
      tcpNoDelay = pgStream.getSocket().getTcpNoDelay()

    } catch {
      case ex: SocketException =>
      // ignore it
    }
    // close the existing stream
    pgStream.close()

    val socket = createSocket(timeout)
    changeSocket(socket)
    setEncoding(Encoding.getJVMEncoding("UTF-8"))
    // set the buffer sizes and timeout
    socket.setReceiveBufferSize(receiveBufferSize)
    socket.setSendBufferSize(sendBufferSize)
    setNetworkTimeout(soTimeout)
    socket.setKeepAlive(keepAlive)
    socket.setTcpNoDelay(tcpNoDelay)
  }

  /** Constructor: Connect to the PostgreSQL back end and return a stream
    * connection.
    *
    * @param socketFactory
    *   socket factory
    * @param hostSpec
    *   the host and port to connect to
    * @throws IOException
    *   if an IOException occurs below it.
    * @deprecated
    *   use {@link #PGStream(SocketFactory, org.postgresql.util.HostSpec, int,
    *   int)}
    */
  @deprecated
  @throws[IOException]
  def this(socketFactory: SocketFactory, hostSpec: HostSpec) = {
    this(socketFactory, hostSpec, 0, 8192)
  }

  def getHostSpec(): HostSpec = hostSpec

  def getSocket(): Socket = connection

  def getSocketFactory(): SocketFactory = socketFactory

  /** Check for pending backend messages without blocking. Might return false
    * when there actually are messages waiting, depending on the characteristics
    * of the underlying socket. This is used to detect asynchronous notifies
    * from the backend, when available.
    *
    * @return
    *   true if there is a pending backend message
    * @throws IOException
    *   if something wrong happens
    */
  @throws[IOException]
  def hasMessagePending(): Boolean = boundary {

    var available = false

    // In certain cases, available returns 0, yet there are bytes
    if (pgInput.available() > 0) {
      break(true)
    }
    val now = System.nanoTime() / 1000000

    if (now < nextStreamAvailableCheckTime && minStreamAvailableCheckDelay != 0) {
      // Do not use ".peek" too often
      break(false)
    }

    val soTimeout = getNetworkTimeout()
    connection.setSoTimeout(1)
    // Scala Native: `return false` inside try/catch becomes a flag tested after it. A break inside `try` throws
    // boundary.Break, and on Native a throw runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    var nothingPending = false
    try {
      if (!pgInput.ensureBytes(1, false)) {
        nothingPending = true
      } else {
        available = pgInput.peek() != -1
      }
    } catch {
      case e: SocketTimeoutException =>
        nothingPending = true
    } finally {
      connection.setSoTimeout(soTimeout)
    }
    if (nothingPending) {
      break(false)
    }

    /*
    If none available then set the next check time
    In the event that there more async bytes available we will continue to get them all
    see issue 1547 https://github.com/pgjdbc/pgjdbc/issues/1547
     */
    if (!available) {
      nextStreamAvailableCheckTime = now + minStreamAvailableCheckDelay
    }
    available
  }

  def setMinStreamAvailableCheckDelay(delay: Int): Unit = {
    this.minStreamAvailableCheckDelay = delay
  }

  @throws[IOException]
  private def createSocket(timeout: Int): Socket = {
    var socket: Socket | Null = null
    try {
      socket = socketFactory.createSocket()
      val s = socket.nn
      val localSocketAddress = hostSpec.getLocalSocketAddress()
      if (localSocketAddress != null) {
        s.bind(
          new InetSocketAddress(InetAddress.getByName(localSocketAddress), 0)
        )
      }
      if (!s.isConnected()) {
        // When using a SOCKS proxy, the host might not be resolvable locally,
        // thus we defer resolution until the traffic reaches the proxy. If there
        // is no proxy, we must resolve the host to an IP to connect the socket.
        val address =
          if (hostSpec.shouldResolve())
            new InetSocketAddress(hostSpec.getHost(), hostSpec.getPort())
          else
            InetSocketAddress.createUnresolved(
              hostSpec.getHost(),
              hostSpec.getPort()
            )
        s.connect(address, timeout)
      }
      s
    } catch {
      case ex: Exception =>
        if (socket != null) {
          try {
            socket.nn.close()
          } catch {
            case ex1: Exception =>
              ex.addSuppressed(ex1)
          }
        }
        throw ex
    }
  }

  /** Switch this stream to using a new socket. Any existing socket is
    * <em>not</em> closed; it's assumed that we are changing to a new socket
    * that delegates to the original socket (e.g. SSL).
    *
    * @param socket
    *   the new socket to change to
    * @throws IOException
    *   if something goes wrong
    */
  @throws[IOException]
  def changeSocket(socket: Socket): Unit = {
    // Java assert (disabled by default, no -ea), not executed: connection != socket :
    //     "changeSocket is called with the current socket as argument."
    //     + " This is a no-op, however, it re-allocates buffered streams, so refrain from"
    //     + " excessive changeSocket calls"

    this.connection = socket

    // Submitted by Jason Venner <jason@idiom.com>. Disable Nagle
    // as we are selective about flushing output only when we
    // really need to.
    connection.setTcpNoDelay(true)

    pgInput = new VisibleBufferedInputStream(connection.getInputStream(), 8192)
    val sendBufferSize =
      Math.min(maxSendBufferSize, Math.max(8192, socket.getSendBufferSize()))
    pgOutput =
      new PgBufferedOutputStream(connection.getOutputStream(), sendBufferSize)

    if (encoding != null) {
      setEncoding(encoding)
    }
  }

  def getEncoding(): Encoding = encoding

  /** Change the encoding used by this connection.
    *
    * @param encoding
    *   the new encoding to use
    * @throws IOException
    *   if something goes wrong
    */
  @throws[IOException]
  def setEncoding(encoding: Encoding): Unit = boundary {
    if (this.encoding != null && this.encoding.name().equals(encoding.name())) {
      break()
    }
    // Close down any old writer.
    if (encodingWriter != null) {
      encodingWriter.close()
    }

    this.encoding = encoding

    // Intercept flush() downcalls from the writer; our caller
    // will call PGStream.flush() as needed.
    val interceptor: OutputStream = new FilterOutputStream(pgOutput) {
      @throws[IOException]
      override def flush(): Unit = {}

      @throws[IOException]
      override def close(): Unit = {
        super.flush()
      }
    }

    encodingWriter = encoding.getEncodingWriter(interceptor)
  }

  /** Get a Writer instance that encodes directly onto the underlying stream.
    *
    * <p>The returned Writer should not be closed, as it's a shared object.
    * Writer.flush needs to be called when switching between use of the Writer
    * and use of the PGStream write methods, but it won't actually flush output
    * all the way out -- call {@link #flush} to actually ensure all output has
    * been pushed to the server.</p>
    *
    * @return
    *   the shared Writer instance
    * @throws IOException
    *   if something goes wrong.
    */
  @throws[IOException]
  def getEncodingWriter(): Writer = {
    if (encodingWriter == null) {
      throw new IOException("No encoding has been set on this connection")
    }
    encodingWriter
  }

  /** Sends a single character to the back end.
    *
    * @param val
    *   the character to be sent
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def sendChar(`val`: Int): Unit = {
    pgOutput.write(`val`)
  }

  /** Sends a 4-byte integer to the back end.
    *
    * @param val
    *   the integer to be sent
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def sendInteger4(`val`: Int): Unit = {
    pgOutput.writeInt4(`val`)
  }

  /** Sends a 2-byte integer (short) to the back end.
    *
    * @param val
    *   the integer to be sent
    * @throws IOException
    *   if an I/O error occurs or {@code val} cannot be encoded in 2 bytes
    */
  @throws[IOException]
  def sendInteger2(`val`: Int): Unit = {
    if (`val` < 0 || `val` > 65535) {
      throw new IllegalArgumentException(
        "Tried to send an out-of-range integer as a 2-byte unsigned int value: " + `val`
      )
    }
    pgOutput.writeInt2(`val`)
  }

  /** Send an array of bytes to the backend.
    *
    * @param buf
    *   The array of bytes to be sent
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def send(buf: Array[Byte]): Unit = {
    pgOutput.write(buf)
  }

  /** Send a fixed-size array of bytes to the backend. If {@code buf.length <
    * siz}, pad with zeros. If {@code buf.length > siz}, truncate the array.
    *
    * @param buf
    *   the array of bytes to be sent
    * @param siz
    *   the number of bytes to be sent
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def send(buf: Array[Byte], siz: Int): Unit = {
    send(buf, 0, siz)
  }

  /** Send a fixed-size array of bytes to the backend. If {@code length < siz},
    * pad with zeros. If {@code length > siz}, truncate the array.
    *
    * @param buf
    *   the array of bytes to be sent
    * @param off
    *   offset in the array to start sending from
    * @param siz
    *   the number of bytes to be sent
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def send(buf: Array[Byte], off: Int, siz: Int): Unit = {
    val bufamt = buf.length - off
    pgOutput.write(buf, off, Math.min(bufamt, siz))
    if (siz > bufamt) {
      pgOutput.writeZeros(siz - bufamt)
    }
  }

  /** Send a fixed-size array of bytes to the backend. If {@code length < siz},
    * pad with zeros. If {@code length > siz}, truncate the array.
    *
    * @param writer
    *   the stream writer to invoke to send the bytes
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def send(writer: ByteStreamWriter): Unit = {
    val fixedLengthStream =
      new FixedLengthOutputStream(writer.getLength(), pgOutput)
    try {
      writer.writeTo(new ByteStreamWriter.ByteStreamTarget {
        override def getOutputStream(): OutputStream = fixedLengthStream
      })
    } catch {
      case ioe: IOException =>
        throw ioe
      case re: Exception =>
        throw new IOException("Error writing bytes to stream", re)
    }
    pgOutput.writeZeros(fixedLengthStream.remaining())
  }

  /** Receives a single character from the backend, without advancing the
    * current protocol stream position.
    *
    * @return
    *   the character received
    * @throws IOException
    *   if an I/O Error occurs
    */
  @throws[IOException]
  def peekChar(): Int = {
    val c = pgInput.peek()
    if (c < 0) {
      throw new EOFException()
    }
    c
  }

  /** Receives a single character from the backend.
    *
    * @return
    *   the character received
    * @throws IOException
    *   if an I/O Error occurs
    */
  @throws[IOException]
  def receiveChar(): Int = {
    val c = pgInput.read()
    if (c < 0) {
      throw new EOFException()
    }
    c
  }

  /** Receives a four byte integer from the backend.
    *
    * @return
    *   the integer received from the backend
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def receiveInteger4(): Int = pgInput.readInt4()

  /** Receives a two byte integer from the backend as an unsigned integer
    * (0..65535).
    *
    * @return
    *   the integer received from the backend
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  def receiveInteger2(): Int = pgInput.readInt2()

  /** Receives a fixed-size string from the backend.
    *
    * @param len
    *   the length of the string to receive, in bytes.
    * @return
    *   the decoded string
    * @throws IOException
    *   if something wrong happens
    */
  @throws[IOException]
  def receiveString(len: Int): String = {
    if (!pgInput.ensureBytes(len)) {
      throw new EOFException()
    }

    val res = encoding.decode(pgInput.getBuffer(), pgInput.getIndex(), len)
    pgInput.skip(len)
    res
  }

  /** Receives a fixed-size string from the backend, and tries to avoid "UTF-8
    * decode failed" errors.
    *
    * @param len
    *   the length of the string to receive, in bytes.
    * @return
    *   the decoded string
    * @throws IOException
    *   if something wrong happens
    */
  @throws[IOException]
  def receiveErrorString(len: Int): EncodingPredictor.DecodeResult = {
    if (!pgInput.ensureBytes(len)) {
      throw new EOFException()
    }

    var res: EncodingPredictor.DecodeResult | Null = null
    try {
      val value = encoding.decode(pgInput.getBuffer(), pgInput.getIndex(), len)
      // no autodetect warning as the message was converted on its own
      res = new EncodingPredictor.DecodeResult(value, null)
    } catch {
      case e: IOException =>
        res = EncodingPredictor.decode(
          pgInput.getBuffer(),
          pgInput.getIndex(),
          len
        )
        if (res == null) {
          val enc = Encoding.defaultEncoding()
          val value = enc.decode(pgInput.getBuffer(), pgInput.getIndex(), len)
          res = new EncodingPredictor.DecodeResult(value, enc.name())
        }
    }
    pgInput.skip(len)
    res.nn
  }

  /** Receives a null-terminated string from the backend. If we don't see a
    * null, then we assume something has gone wrong.
    *
    * @return
    *   string from back end
    * @throws IOException
    *   if an I/O error occurs, or end of file
    */
  @throws[IOException]
  def receiveString(): String = {
    val len = pgInput.scanCStringLength()
    val res = encoding.decode(pgInput.getBuffer(), pgInput.getIndex(), len - 1)
    pgInput.skip(len)
    res
  }

  /** Receives a null-terminated string from the backend and attempts to decode
    * to a {@link Encoding#decodeCanonicalized(byte[], int, int) canonical}
    * {@code String}. If we don't see a null, then we assume something has gone
    * wrong.
    *
    * @return
    *   string from back end
    * @throws IOException
    *   if an I/O error occurs, or end of file
    * @see
    *   Encoding#decodeCanonicalized(byte[], int, int)
    */
  @throws[IOException]
  def receiveCanonicalString(): String = {
    val len = pgInput.scanCStringLength()
    val res = encoding.decodeCanonicalized(
      pgInput.getBuffer(),
      pgInput.getIndex(),
      len - 1
    )
    pgInput.skip(len)
    res
  }

  /** Receives a null-terminated string from the backend and attempts to decode
    * to a {@link Encoding#decodeCanonicalizedIfPresent(byte[], int, int)
    * canonical} {@code String}. If we don't see a null, then we assume
    * something has gone wrong.
    *
    * @return
    *   string from back end
    * @throws IOException
    *   if an I/O error occurs, or end of file
    * @see
    *   Encoding#decodeCanonicalizedIfPresent(byte[], int, int)
    */
  @throws[IOException]
  def receiveCanonicalStringIfPresent(): String = {
    val len = pgInput.scanCStringLength()
    val res = encoding.decodeCanonicalizedIfPresent(
      pgInput.getBuffer(),
      pgInput.getIndex(),
      len - 1
    )
    pgInput.skip(len)
    res
  }

  /** Read a tuple from the back end. A tuple is a two dimensional array of
    * bytes. This variant reads the V3 protocol's tuple representation.
    *
    * @return
    *   tuple from the back end
    * @throws IOException
    *   if a data I/O error occurs
    * @throws SQLException
    *   if read more bytes than set maxResultBuffer
    */
  @throws[IOException]
  @throws[OutOfMemoryError]
  @throws[SQLException]
  def receiveTupleV3(): Tuple = {
    val messageSize = receiveInteger4() // MESSAGE SIZE
    val nf = receiveInteger2()
    // size = messageSize - 4 bytes of message size - 2 bytes of field count - 4 bytes for each column length
    val dataToReadSize = messageSize - 4 - 2 - 4 * nf
    setMaxRowSizeBytes(dataToReadSize)

    val answer = new Array[Array[Byte] | Null](nf)

    increaseByteCounter(dataToReadSize)
    var oom: OutOfMemoryError | Null = null
    var i = 0
    while (i < nf) {
      val size = receiveInteger4()
      if (size != -1) {
        try {
          val column = new Array[Byte](size)
          answer(i) = column
          receive(column, 0, size)
        } catch {
          case oome: OutOfMemoryError =>
            oom = oome
            skip(size)
        }
      }
      i += 1
    }

    if (oom != null) {
      throw oom.nn
    }

    new Tuple(answer)
  }

  /** Reads in a given number of bytes from the backend.
    *
    * @param siz
    *   number of bytes to read
    * @return
    *   array of bytes received
    * @throws IOException
    *   if a data I/O error occurs
    */
  @throws[IOException]
  def receive(siz: Int): Array[Byte] = {
    val answer = new Array[Byte](siz)
    receive(answer, 0, siz)
    answer
  }

  /** Reads in a given number of bytes from the backend.
    *
    * @param buf
    *   buffer to store result
    * @param off
    *   offset in buffer
    * @param siz
    *   number of bytes to read
    * @throws IOException
    *   if a data I/O error occurs
    */
  @throws[IOException]
  def receive(buf: Array[Byte], off: Int, siz: Int): Unit = {
    var s = 0

    while (s < siz) {
      val w = pgInput.read(buf, off + s, siz - s)
      if (w < 0) {
        throw new EOFException()
      }
      s += w
    }
  }

  @throws[IOException]
  def skip(size: Int): Unit = {
    var s = 0L
    while (s < size) {
      s += pgInput.skip(size - s)
    }
  }

  /** Copy data from an input stream to the connection.
    *
    * @param inStream
    *   the stream to read data from
    * @param remaining
    *   the number of bytes to copy
    * @throws IOException
    *   if error occurs when writing the data to the output stream
    * @throws SourceStreamIOException
    *   if error occurs when reading the data from the input stream
    */
  @throws[IOException]
  def sendStream(inStream: InputStream, remaining: Int): Unit = {
    pgOutput.write(inStream, remaining)
  }

  /** Writes the given amount of zero bytes to the output stream
    * @param length
    *   the number of zeros to write
    * @throws IOException
    *   in case writing to the output stream fails
    * @throws SourceStreamIOException
    *   in case reading from the source stream fails
    */
  @throws[IOException]
  def sendZeros(length: Int): Unit = {
    pgOutput.writeZeros(length)
  }

  /** Flush any pending output to the backend.
    *
    * @throws IOException
    *   if an I/O error occurs
    */
  @throws[IOException]
  override def flush(): Unit = {
    if (encodingWriter != null) {
      encodingWriter.flush()
    }
    pgOutput.flush()
  }

  /** Consume an expected EOF from the backend.
    *
    * @throws IOException
    *   if an I/O error occurs
    * @throws SQLException
    *   if we get something other than an EOF
    */
  @throws[SQLException]
  @throws[IOException]
  def receiveEOF(): Unit = boundary {
    val c = pgInput.read()
    if (c < 0) {
      break()
    }
    throw new PSQLException(
      GT.tr("Expected an EOF from server, got: {0}", Int.box(c)),
      PSQLState.COMMUNICATION_ERROR
    )
  }

  /** Closes the connection.
    *
    * @throws IOException
    *   if an I/O Error occurs
    */
  @throws[IOException]
  override def close(): Unit = {
    if (encodingWriter != null) {
      encodingWriter.close()
    }

    pgOutput.close()
    pgInput.close()
    connection.close()
  }

  @throws[IOException]
  def setNetworkTimeout(milliseconds: Int): Unit = {
    connection.setSoTimeout(milliseconds)
    pgInput.setTimeoutRequested(milliseconds != 0)
  }

  @throws[IOException]
  def getNetworkTimeout(): Int = connection.getSoTimeout()

  /** Method to set MaxResultBuffer inside PGStream.
    *
    * @param value
    *   value of new max result buffer as string (cause we can expect % or
    *   chars to use multiplier)
    * @throws PSQLException
    *   exception returned when occurred parsing problem.
    */
  @throws[PSQLException]
  def setMaxResultBuffer(value: String | Null): Unit = {
    maxResultBuffer = PGPropertyMaxResultBufferParser.parseProperty(value)
  }

  /** Get MaxResultBuffer from PGStream.
    *
    * @return
    *   size of MaxResultBuffer
    */
  def getMaxResultBuffer(): Long = maxResultBuffer

  /** The idea behind this method is to keep in maxRowSize the size of biggest
    * read data row. As there may be many data rows send after each other for a
    * query, then value in maxRowSize would contain value noticed so far,
    * because next data rows and their sizes are not read for that moment. We
    * want it increasing, because the size of the biggest among data rows will
    * be used during computing new adaptive fetch size for the query.
    *
    * @param rowSizeBytes
    *   new value to be set as maxRowSizeBytes
    */
  def setMaxRowSizeBytes(rowSizeBytes: Int): Unit = {
    if (rowSizeBytes > maxRowSizeBytes) {
      maxRowSizeBytes = rowSizeBytes
    }
  }

  /** Get actual max row size noticed so far.
    *
    * @return
    *   value of max row size
    */
  def getMaxRowSizeBytes(): Int = maxRowSizeBytes

  /** Clear value of max row size noticed so far.
    */
  def clearMaxRowSizeBytes(): Unit = {
    maxRowSizeBytes = -1
  }

  /** Clear count of byte buffer.
    */
  def clearResultBufferCount(): Unit = {
    resultBufferByteCount = 0
  }

  def getProtocolVersion(): ProtocolVersion | Null = protocolVersion

  def setProtocolVersion(protocolVersion: ProtocolVersion): Unit = {
    this.protocolVersion = protocolVersion
  }

  /** Increase actual count of buffer. If buffer count is bigger than max result
    * buffer limit, then gonna return an exception.
    *
    * @param value
    *   size of bytes to add to byte buffer.
    * @throws SQLException
    *   exception returned when result buffer count is bigger than max result
    *   buffer.
    */
  @throws[SQLException]
  private def increaseByteCounter(value: Long): Unit = {
    if (maxResultBuffer != -1) {
      resultBufferByteCount += value
      if (resultBufferByteCount > maxResultBuffer) {
        throw new PSQLException(
          GT.tr(
            "Result set exceeded maxResultBuffer limit. Received:  {0}; Current limit: {1}",
            String.valueOf(resultBufferByteCount),
            String.valueOf(maxResultBuffer)
          ),
          PSQLState.COMMUNICATION_ERROR
        )
      }
    }
  }

  def isClosed(): Boolean = connection.isClosed()
}

object PGStream {

  /** Marker distinguishing the private field-initialising primary constructor
    * from pgjdbc's public `PGStream(SocketFactory, HostSpec, int)` constructor,
    * which has the same erased shape. Scala requires every auxiliary
    * constructor to start by calling the primary one, and the copy constructor
    * must not open a socket before it has read the old socket's options.
    */
  private[core] object Init
}
