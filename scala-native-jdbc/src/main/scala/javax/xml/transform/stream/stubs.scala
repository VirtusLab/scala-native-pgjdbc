package javax.xml.transform.stream

import javax.xml.transform.{Source, Result}

class StreamSource(reader: java.io.Reader) extends Source
class StreamResult(writer: java.io.Writer) extends Result
