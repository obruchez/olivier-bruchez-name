package models

import play.twirl.api.Html
import util.FileType

import java.net.URL
import scala.io.{Codec, Source}
import scala.util.Try

case class HtmlContent(htmlString: String) extends FileContent(FileType.Html) {
  def withoutRootParagraph: HtmlContent = {
    val trimmed = htmlString.trim

    if (trimmed.startsWith("<p>") && trimmed.endsWith("</p>"))
      copy(htmlString = trimmed.substring("<p>".length, trimmed.length - "</p>".length))
    else
      this
  }

  def withNonBreakingSpaces: HtmlContent = {
    val updatedString = HtmlContent.charactersWithNonBreakingSpaces.foldLeft(htmlString) {
      // not before ">": the " />" that closes a tag is left alone
      case (s, c) => s.replaceAll(s" \\$c(?!>)", s"&nbsp;$c")
    }

    copy(htmlString = updatedString)
  }

  def withCssClassAddedToHeadings(heading: String, cssClass: String): HtmlContent = {
    val quotes = "\""
    val updatedString = htmlString.replaceAll(
      s"(<$heading>.*</$heading>)",
      s"<div class=$quotes$cssClass$quotes>$$1</div>"
    )

    copy(htmlString = updatedString)
  }

  def html: Html =
    Html(htmlString)
}

object HtmlContent {
  def apply(url: URL): Try[HtmlContent] = Try {
    val markdownString = Source.fromURL(url)(using Codec("UTF-8")).mkString
    apply(markdownString)
  }

  def fromHtmlString(string: String): HtmlContent =
    apply(string)

  def fromNonHtmlString(string: String): HtmlContent =
    apply(xml.Utility.escape(string))

  /** For plain text (a title): the space before French punctuation never ends a line. */
  def textWithNonBreakingSpaces(text: String): String =
    charactersWithNonBreakingSpaces.foldLeft(text) { case (s, c) => s.replace(s" $c", s"\u00a0$c") }

  /** The spaces French puts next to its punctuation, replaced by `space`. */
  def frenchSpaces(text: String, space: String): String =
    AfterGuillemet.replaceAllIn(
      BeforePunctuation
        .replaceAllIn(text, m => java.util.regex.Matcher.quoteReplacement(space + m.group(1))),
      java.util.regex.Matcher.quoteReplacement("«" + space)
    )

  /** Every text of a page, whatever it is (a comment, the title of a work, a place...) and whatever
    * the language of the page: the space before a colon, a question mark, a slash... and the one
    * inside guillemets never end a line. Only French writes such spaces before punctuation. Tags
    * are left alone, and so is what must stay exactly as written (code, scripts).
    */
  def withFrenchSpaces(html: Html): Html = {
    val matcher = Segment.pattern.matcher(html.body)
    val result = new java.lang.StringBuilder(html.body.length + 1024)

    while (matcher.find()) {
      val segment = matcher.group()
      result.append(if (segment.startsWith("<")) segment else frenchSpaces(segment, "&nbsp;"))
    }

    Html(result.toString)
  }

  /** The data is written with the characters of a keyboard: the straight apostrophe, three dots,
    * the straight quotation mark. A page shows the ones of a printed text: the curly apostrophe
    * (’), the ellipsis (…), and the quotation marks of the language of the text, « » in French and
    * “ ” in English (inside them, “ ” in French and ‘ ’ in English).
    *
    * Left as they are: minutes, feet and inches (4'33", 2.5"). The apostrophe between thousands
    * (20'000) is not.
    */
  def typographic(text: String)(implicit language: Language): String =
    typographicText(text, language, "\u00a0", ' ', ' ', new Quotations)

  /** The same for every text of a page. Tags are left alone, and so is what must stay exactly as
    * written (code, scripts). A text is in the language of the page, unless an element around it
    * says otherwise (lang="..."): a comment that has no translation, a quotation.
    */
  def withTypography(html: Html)(implicit language: Language): Html = {
    val segments = Segment.findAllIn(html.body).toVector
    val result = new java.lang.StringBuilder(html.body.length + 1024)
    val quotations = new Quotations
    // The elements that are open, innermost first, with the language each one states
    var open = List[(String, Option[Language])]()

    def isText(segment: String): Boolean = !segment.startsWith("<")

    def isInline(segment: String): Boolean =
      TagName.findFirstMatchIn(segment).exists(tag => InlineElements(tag.group(2).toLowerCase))

    // The character next to a text, on the other side of the inline tags around it ("<i>Dune</i>")
    def neighbour(from: Int, step: Int): Char = {
      var index = from + step

      while (index >= 0 && index < segments.length) {
        val segment = segments(index)

        if (isText(segment))
          return if (step < 0) lastCharacter(segment) else firstCharacter(segment)
        else if (segment.regionMatches(true, 0, "<code", 0, 5)) return 'x'
        else if (!isInline(segment)) return ' '

        index += step
      }

      ' '
    }

    for (index <- segments.indices) {
      val segment = segments(index)

      if (isText(segment))
        result.append(
          typographicText(
            QuotationEntity.replaceAllIn(ApostropheEntity.replaceAllIn(segment, "'"), "\""),
            open.collectFirst { case (_, Some(stated)) => stated }.getOrElse(language),
            "&nbsp;",
            neighbour(index, -1),
            neighbour(index, 1),
            quotations
          )
        )
      else {
        result.append(segment)

        // A quotation does not go on from one paragraph, one cell, one entry to the next
        if (!isInline(segment)) quotations.depth = 0

        TagName.findFirstMatchIn(segment).foreach { tag =>
          val name = tag.group(2).toLowerCase

          if (tag.group(1).nonEmpty) {
            if (open.exists(_._1 == name)) open = open.dropWhile(_._1 != name).drop(1)
          } else if (!VoidElements(name) && !segment.endsWith("/>") && !segment.contains("</"))
            open = (
              name,
              LangAttribute.findFirstMatchIn(segment).flatMap { attribute =>
                Language.fromCode(attribute.group(1).take(2))
              }
            ) :: open
        }
      }
    }

    Html(result.toString)
  }

  /** How deep in quotations a text is: "He said "yes"" opens twice. */
  private class Quotations(var depth: Int = 0)

  private def lastCharacter(text: String): Char =
    if (text.endsWith("&nbsp;")) ' '
    else if (text.endsWith("&quot;")) '"'
    else if (text.endsWith(";") && text.lastIndexOf('&') > text.length - 10) 'x'
    else text.last

  private def firstCharacter(text: String): Char =
    if (text.startsWith("&nbsp;")) ' '
    else if (text.startsWith("&quot;")) '"'
    else if (text.startsWith("&")) 'x'
    else text.head

  /** @param space
    *   the non-breaking space to write inside French quotation marks
    * @param before
    *   the character right before the text, where it stands (a space if none)
    * @param after
    *   the character right after it
    */
  private def typographicText(
      original: String,
      language: Language,
      space: String,
      before: Char,
      after: Char,
      quotations: Quotations
  ): String = {
    val text = Ellipsis.replaceAllIn(original, "…")

    if (!text.exists(character => character == '\'' || QuotationMarks.indexOf(character) >= 0)) text
    else {
      val result = new java.lang.StringBuilder(text.length + 16)

      def at(index: Int): Char =
        if (index < 0) before else if (index >= text.length) after else text.charAt(index)

      def isSpace(character: Char): Boolean = character.isWhitespace || character == '\u00a0'

      // A space, or the non-breaking space as the pages write it
      def spaceBefore(index: Int): Boolean =
        isSpace(at(index - 1)) || text.regionMatches(index - 6, "&nbsp;", 0, 6)

      def spaceAfter(index: Int): Boolean =
        isSpace(at(index + 1)) || text.regionMatches(index + 1, "&nbsp;", 0, 6)

      def canOpen(index: Int): Boolean =
        (spaceBefore(index) || OpeningMarks.indexOf(at(index - 1)) >= 0) && !spaceAfter(index)

      def canClose(index: Int): Boolean =
        !spaceBefore(index) && (spaceAfter(index) || !at(index + 1).isLetterOrDigit)

      // Something is between single quotes only if a closing one comes later: one that ends a word
      // (a number can follow it: the one of a footnote)
      def isClosed(from: Int): Boolean =
        (from until text.length).exists { index =>
          text.charAt(index) == '\'' && index > from &&
          !isSpace(text.charAt(index - 1)) &&
          (!at(index + 1).isLetterOrDigit || (at(index + 1).isDigit && text
            .charAt(index - 1)
            .isLetter))
        }

      // 20'000: the apostrophe that separates thousands, followed by exactly three digits
      def isThousands(index: Int): Boolean =
        text.drop(index + 1).takeWhile(_.isDigit).length == 3

      def opened(index: Int): Unit = {
        quotations.depth += 1
        result.append(
          (language, quotations.depth) match {
            case (Language.French, 1) => if (spaceAfter(index)) "«" else "«" + space
            case (Language.French, _) => "“"
            case (_, 1)               => "“"
            case _                    => "‘"
          }
        )
      }

      def closed(index: Int): Unit = {
        result.append(
          (language, quotations.depth.max(1)) match {
            case (Language.French, 1) => if (spaceBefore(index)) "»" else space + "»"
            case (Language.French, _) => "”"
            case (_, 1)               => "”"
            case _                    => "’"
          }
        )
        quotations.depth = (quotations.depth - 1).max(0)
      }

      for (index <- 0 until text.length) {
        val character = text.charAt(index)

        character match {
          case '\'' =>
            if (at(index - 1).isDigit && !at(index + 1).isLetter && !isThousands(index))
              result.append('\'')
            else if (
              (spaceBefore(index) || OpeningMarks.indexOf(at(index - 1)) >= 0) &&
              at(index + 1).isLetter && isClosed(index + 1)
            ) result.append('‘')
            else result.append('’')

          case '"' =>
            val (opens, closes) = (canOpen(index), canClose(index))

            // Inches, seconds: a mark after a number when no quotation is open
            if (at(index - 1).isDigit && quotations.depth == 0 && !opens) result.append('"')
            else if (opens && !closes) opened(index)
            else if (closes && !opens) closed(index)
            else if (quotations.depth > 0) closed(index)
            else opened(index)

          // The marks that were typed as such count too: what is inside them is a second level.
          // In a French text, guillemets typed without spaces («Yallef») get theirs.
          case '«' | '“' =>
            quotations.depth += 1
            result.append(character)
            if (character == '«' && language == Language.French && !spaceAfter(index))
              result.append(space)

          case '»' | '”' =>
            quotations.depth = (quotations.depth - 1).max(0)
            if (character == '»' && language == Language.French && !spaceBefore(index))
              result.append(space)
            result.append(character)

          case _ =>
            result.append(character)
        }
      }

      result.toString
    }
  }

  /** In a machine translation, a quotation that was translated with the text around it is followed
    * by <translated/>, in the XML files as in the Markdown ones. That element is replaced here by
    * the mark of a machine translation, for the whole page at once.
    */
  val TranslatedElement = "translated"

  def withTranslatedMarks(html: Html, mark: => Html): Html =
    if (html.body.contains("<" + TranslatedElement))
      Html(
        Translated
          .replaceAllIn(html.body, _ => java.util.regex.Matcher.quoteReplacement(mark.body.trim))
      )
    else html

  /** A link of the data to a page of the site ("/blog/2008/03/...", "/movies#2026") is written
    * once, as the address in English: on a page in another language, it leads to the page in that
    * language. A link that names the language of its target (hreflang) is left alone: it leads to
    * the other version on purpose.
    */
  def withLocalLinks(html: Html)(implicit language: Language): Html =
    if (language.prefix.isEmpty) html
    else
      Html(
        LocalLink.replaceAllIn(
          html.body,
          m => {
            val (tag, path) = (m.group(0), m.group(1))
            val leftAlone =
              tag.contains("hreflang=") || Language.fromPath(path).nonEmpty ||
                !Language.hasLanguages(path)

            java.util.regex.Matcher.quoteReplacement(
              if (leftAlone) tag
              else tag.replace(s"""href="$path"""", s"""href="${language.url(path)}"""")
            )
          }
        )
      )

  private val LocalLink = """<a\b[^>]*?\shref="(/[^"]*)"[^>]*>""".r

  private val Translated =
    s"\\s*<$TranslatedElement\\s*/>|\\s*<$TranslatedElement>\\s*</$TranslatedElement>".r

  private val Segment = "(?is)<(script|style|pre|code|textarea)\\b.*?</\\1>|<[^>]*>|[^<]+".r
  // The slash too: "Basel / Berlin" does not start a line with its slash
  private val BeforePunctuation = " ([:;!?»/])".r

  // The first three dots of a row: "...." is an ellipsis and the full stop of its sentence
  private val Ellipsis = """(?<!\.)\.\.\.""".r
  // The apostrophe as templates and XML write it
  private val ApostropheEntity = "&#x27;|&#39;|&apos;".r
  // The quotation mark as templates and Markdown write it
  private val QuotationEntity = "&quot;|&#34;|&#x22;".r
  private val QuotationMarks = "\"«»“”"
  // What can stand right before an opening quotation mark
  private val OpeningMarks = "([{«“\"‘'-–—/"
  private val TagName = """^<(/?)([A-Za-z][A-Za-z0-9-]*)""".r
  private val LangAttribute = """\slang="([A-Za-z-]+)"""".r
  // Elements that sit inside a line of text: a quotation can start before one and end after it
  private val InlineElements = Set(
    "a",
    "abbr",
    "b",
    "cite",
    "em",
    "i",
    "mark",
    "q",
    "s",
    "small",
    "span",
    "strong",
    "sub",
    "sup",
    "time",
    "u"
  )
  private val VoidElements = Set(
    "area",
    "base",
    "br",
    "col",
    "embed",
    "hr",
    "img",
    "input",
    "link",
    "meta",
    "source",
    "track",
    "wbr"
  )
  private val AfterGuillemet = "« ".r

  private val charactersWithNonBreakingSpaces = Seq(';', ':', '!', '?', '/', '–', '—', '»')
}
