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

  /** The comments (<comments>) and the quotations (<quote>) of an item, in the order of the file. A
    * comment and its translation, which follows it, make one note.
    */
  def notesFromNode(node: Node): Seq[Note] =
    node.child.foldLeft(Seq.empty[Note]) { (notes, child) =>
      val version =
        commentsFromString(child.child.mkString)
          .map(Version(_, languageOfNode(child), isAutomatic(child)))

      (child.label, version, notes.lastOption) match {
        case ("quote", Some(quote), _) =>
          notes :+ Note.Quote(quote)
        // The same comment in another language
        case ("comments", Some(comment), Some(Note.Comment(text)))
            if !text.versions.exists(_.language == comment.language) =>
          notes.init :+ Note.Comment(Localized(text.versions :+ comment))
        case ("comments", Some(comment), _) =>
          notes :+ Note.Comment(Localized(Seq(comment)))
        case _ =>
          notes
      }
    }

  /** The same for texts written in Markdown (life principles, worldview). In a translation, a
    * quotation that was translated with the text around it is followed by an empty element,
    * <translated/>: it is kept as it is in the Markdown, and shown as a mark by the page
    * (HtmlContent.withTranslatedMarks).
    */
  def markdownTextFromNodes(nodes: NodeSeq): Text =
    Localized(nodes.flatMap { node =>
      val text = node.child.map {
        case element: scala.xml.Elem if element.label == HtmlContent.TranslatedElement =>
          s"<${HtmlContent.TranslatedElement}/>"
        case other => other.text
      }.mkString

      Option(text).map(_.trim).filter(_.nonEmpty).map { markdown =>
        Version(
          MarkdownContent(markdown).toHtmlContent.get,
          languageOfNode(node),
          isAutomatic(node)
        )
      }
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

  /** Every image of the item, the cover first. */
  def imagesFromNode(node: Node, directory: String): Seq[ItemImage] =
    (node \ "image").flatMap { image =>
      def attribute(name: String): Option[String] = Some((image \@ name).trim).filter(_.nonEmpty)

      def composed(file: String): String =
        java.text.Normalizer.normalize(file, java.text.Normalizer.Form.NFC)

      Some(image.text.trim)
        .filter(_.nonEmpty)
        .map { file =>
          ItemImage(
            s"$directory/${composed(file)}",
            credit = attribute("credit"),
            source = attribute("url")
              .filter(url => url.startsWith("https://") || url.startsWith("http://")),
            whole = attribute("from")
              .filter(_ => attribute("derived").contains("blurred"))
              .map(file => s"$directory/${composed(file)}")
          )
        }
    }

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
