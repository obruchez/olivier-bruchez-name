package models

/** A part of what I noted about an item, where my own words and quotations come one after the other
  * (the articles): the parts are kept in the order they were written in.
  */
sealed trait Note

object Note {

  /** My own words, in each language they exist in. */
  case class Comment(text: Text) extends Note

  /** A passage of the work itself. It is never translated: it stays in its language. */
  case class Quote(text: Version[HtmlContent]) extends Note

  /** My own words among the notes of an entry, in the order they were written. */
  def comments(notes: Seq[Note]): Seq[Text] = notes.collect { case Comment(text) => text }

  /** The passages quoted among the notes of an entry, in the order they were written. */
  def quotes(notes: Seq[Note]): Seq[Version[HtmlContent]] = notes.collect { case Quote(text) =>
    text
  }
}
