package javax.net

import java.net.{InetAddress, Socket}
import scala.scalanative.reflect.annotation.EnableReflectiveInstantiation

// Our own definition of a class that also exists in the JDK (javax.net.SocketFactory), with the JDK's
// abstract members so that subclasses type-check against either definition (as a javalib shim would).
@EnableReflectiveInstantiation
abstract class SocketFactory {
  def createSocket(host: String, port: Int): Socket
  def createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket
  def createSocket(host: InetAddress, port: Int): Socket
  def createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket
}
