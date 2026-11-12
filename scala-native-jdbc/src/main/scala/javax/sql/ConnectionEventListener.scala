package javax.sql

import java.util.EventListener

trait ConnectionEventListener extends EventListener {
  def connectionClosed(event: ConnectionEvent): Unit
  def connectionErrorOccurred(event: ConnectionEvent): Unit
}
