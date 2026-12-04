package util

import java.net.URL
import models._
import org.joda.time.Partial
import scala.util.Try
import scala.xml.{Node, NodeSeq}

object Parsing {

  /** The introduction of a list in each language it exists in. Several `introduction` elements in
    * the same language are the paragraphs of one introduction.
    */
  def introductionsFromNode(node: Node): Try[Localized[Introduction]] = Try {
    val paragraphs = (node \\ "introduction").map { introductionNode =>
      (
        languageOfNode(introductionNode),
        isAutomatic(introductionNode),
        MarkdownContent(introductionNode.text).toHtmlContent.get
      )
    }

    Localized(paragraphs.map(_._1).distinct.map { language =>
      val ofLanguage = paragraphs.filter(_._1 == language)

      Version(
        Introduction(
          shortVersion = ofLanguage.head._3,
          fullVersion = HtmlContent.fromHtmlString(ofLanguage.map(_._3.htmlString).mkString(" "))
        ),
        language,
        automatic = ofLanguage.exists(_._2)
      )
    })
  }

  /** The language a text is marked with: lang="en" or lang="fr". */
  def languageOfNode(node: Node): Option[Language] = Language.fromCode(node \@ "lang")

  /** True for a machine translation: translation="auto". */
  def isAutomatic(node: Node): Boolean = (node \@ "translation").trim == "auto"

  /** A comment or a description (elements of the same name) in each language it exists in. */
  def textFromNodes(nodes: NodeSeq): Text =
    Localized(nodes.flatMap { node =>
      commentsFromString(node.child.mkString)
        .map(Version(_, languageOfNode(node), isAutomatic(node)))
    })

  def picturesFromNode(node: Node): Seq[Pictures] =
    (node \\ "pictures").map { pictures =>
      Pictures(
        title = Option(pictures.text.trim).filter(_.nonEmpty),
        url = Url.parse(pictures \@ "url")
      )
    }

  /** `directory` is the list's directory under data/images. */
  def imageFromNode(node: Node, directory: String): Option[String] =
    (node \ "image").headOption
      .map(_.text.trim)
      .filter(_.nonEmpty)
      // File names are stored with composed accents (NFC), whereas names pasted from the macOS
      // Finder come decomposed (NFD): "é" as "e" followed by a combining accent
      .map(file => java.text.Normalizer.normalize(file, java.text.Normalizer.Form.NFC))
      .map(file => s"$directory/$file")

  /** Where the image comes from (e.g. the photo in its Flickr album), if stated. */
  def imageUrlFromNode(node: Node): Option[String] =
    (node \ "image").headOption
      .map(image => (image \@ "url").trim)
      .filter(url => url.startsWith("https://") || url.startsWith("http://"))

  def commentsFromString(string: String): Option[HtmlContent] =
    Option(string).map(_.trim).filter(_.nonEmpty).map(HtmlContent(_))

  def nonEmptyTexts(nodes: NodeSeq): Seq[String] =
    nodes.map(_.text.trim).filter(_.nonEmpty)

  def dateFromString(string: String): Try[Partial] =
    Date.partialFromYyyymmddString(string.trim)

  def ratingFromString(string: String): Option[Double] =
    Option(string).map(_.trim).filter(_.nonEmpty).map(_.toDouble - 1)

  def isTrue(string: String): Boolean =
    Set("on", "true", "y", "yes", "1").contains(string.trim.toLowerCase)
}
