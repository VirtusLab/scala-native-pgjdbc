// Socket.getReceiveBufferSize/getSendBufferSize on Linux return the kernel's doubled value
// Upstream: Scala Native javalib 0.5.13 (java/net/AbstractPlainSocketImpl.scala, getOption: the raw getsockopt value)
// Expected (JDK on Linux): after setReceiveBufferSize(n) / setSendBufferSize(n), the getters return n (when n is above
//   the kernel minimum). Linux stores twice the requested SO_RCVBUF/SO_SNDBUF (socket(7)), and the JDK halves what
//   getsockopt returns on Linux so the option reads back symmetrically (NET_GetSockOpt, "make them symmetric").
// Actual (Native, Linux): the doubled value. macOS does not double, so both agree there.
// Run: ./repro.sh   (meaningful on Linux; on other systems it prints NOT REPRODUCED)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

import java.net.{InetAddress, ServerSocket, Socket}

object Repro {
  def main(args: Array[String]): Unit = {
    val server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress)
    val socket = new Socket(InetAddress.getLoopbackAddress, server.getLocalPort)
    val accepted = server.accept()
    try
      for (size <- List(8192, 65536)) {
        // pgjdbc's PGStream sets the sizes on a connected socket and reads them back.
        socket.setReceiveBufferSize(size)
        socket.setSendBufferSize(size)
        val rcv = socket.getReceiveBufferSize
        val snd = socket.getSendBufferSize
        val msg = s"set $size: getReceiveBufferSize = $rcv, getSendBufferSize = $snd"
        println(if (rcv == size && snd == size) s"OK: $msg" else s"BUG: $msg (expected $size for both)")
      }
    finally { accepted.close(); socket.close(); server.close() }
  }
}
