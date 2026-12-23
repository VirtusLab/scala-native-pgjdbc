package example

import java.net.{InetAddress, Socket}

class Sub extends javax.net.SocketFactory {
  override def toString: String = "Sub v1"
  def createSocket(host: String, port: Int): Socket = null
  def createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = null
  def createSocket(host: InetAddress, port: Int): Socket = null
  def createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = null
}
