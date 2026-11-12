package javax.sql

import java.util.EventListener

trait StatementEventListener extends EventListener {
  def statementClosed(event: StatementEvent): Unit
  def statementErrorOccurred(event: StatementEvent): Unit
}
