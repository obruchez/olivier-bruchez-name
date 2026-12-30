package models

import org.joda.time.Partial
import org.jsoup.Jsoup
import play.api.Logging
import util._

import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.format.DateTimeFormatter
import java.time.{Duration => JavaDuration, Instant, LocalDate, OffsetDateTime, ZoneId, ZoneOffset}
import java.util.concurrent.{ConcurrentHashMap, TimeUnit}
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
import scala.util.Try
import scala.xml.{Elem, Node, XML}

/** The blogs I like to read (blogroll.xml), each with its latest post, which is read in its feed.
  */
case class Blogroll(override val introductions: Localized[Introduction], blogs: Seq[Blogroll.Blog])
    extends Cacheable {

  /** The blogs whose latest post is known, the most recent post first. */
  def latestPosts: Seq[(Blogroll.Blog, Blogroll.Post)] =
    blogs
      .flatMap(blog => blog.latest.map(blog -> _))
      .sortBy(_._2.published)(using Ordering[Instant].reverse)

  /** All the blogs, by name. */
  def alphabetical: Seq[Blogroll.Blog] = blogs.sortBy(_.name.toLowerCase)
}

object Blogroll extends Fetchable with Logging {
  type C = Blogroll

  /** @param language
    *   the language the blog is written in, when it has only one
    */
  case class Blog(
      name: String,
      author: Option[String],
      url: String,
      feed: Option[String],
      language: Option[Language],
      latest: Option[Post] = None
  )

  /** @param day
    *   the day of the post, as its author sees it
    */
  case class Post(title: String, url: String, published: Instant, day: LocalDate) {
    def date: Partial = Date.partialFromYyyymmddString(day.toString).get
  }

  override val name = "Blogroll"
  override val sourceUrl = Configuration.baseUrlWithFile("blogroll.xml").get

  val Empty: Blogroll = Blogroll(Localized.empty, Seq())

  // What was read last, shown again when the file cannot be read
  @volatile private var lastRead: Blogroll = Empty

  /** Never fails: a page that shows the blogs must not wait for a file that is not there yet, or
    * break because a blog is down.
    */
  override def fetch(): Try[Blogroll] = Try {
    apply(sourceUrlWithNoCacheParameter)
      .map { blogroll =>
        val read = blogroll.copy(blogs = withLatestPosts(blogroll.blogs))
        lastRead = read
        read
      }
      .recover { case throwable =>
        logger.error("Could not read the blogroll", throwable)
        lastRead
      }
      .get
  }

  def apply(url: java.net.URL): Try[Blogroll] =
    for {
      xml <- Try(XML.load(url))
      blogroll <- apply(xml)
    } yield blogroll

  def apply(rootNode: Node): Try[Blogroll] = Try {
    val blogrollNode = (rootNode \\ "blogroll").head

    def text(node: Node, label: String): Option[String] =
      Some((node \ label).text.trim).filter(_.nonEmpty)

    val blogs =
      for {
        blogNode <- blogrollNode \ "blog"
        name <- text(blogNode, "name")
        url <- text(blogNode, "url").filter(isWebAddress)
      } yield Blog(
        name,
        author = text(blogNode, "author"),
        url,
        feed = text(blogNode, "feed").filter(isWebAddress),
        language = text(blogNode, "language").flatMap(Language.fromCode)
      )

    Blogroll(Parsing.introductionsFromNode(blogrollNode).get, blogs)
  }

  // ---------- The feeds ----------

  // A feed is read again after this long, or at the next reading of the blogroll if it failed
  private val FeedAge = JavaDuration.ofHours(1)
  private val FeedTimeout = JavaDuration.ofSeconds(12)
  private val MaxFeedSize = 8 * 1024 * 1024

  private case class Reading(at: Instant, successful: Boolean, post: Option[Post])

  private val readings = new ConcurrentHashMap[String, Reading]()

  private lazy val client =
    HttpClient
      .newBuilder()
      .connectTimeout(JavaDuration.ofSeconds(6))
      // Also from https to http: that is where some old feeds (Blogger to FeedBurner) send readers
      .followRedirects(HttpClient.Redirect.ALWAYS)
      .build()

  /** The blogs with their latest post. The feeds are read at the same time; one that cannot be read
    * keeps the post it had.
    */
  private def withLatestPosts(blogs: Seq[Blog]): Seq[Blog] = {
    val now = Instant.now()

    val due = blogs.flatMap(_.feed).distinct.filter { feed =>
      Option(readings.get(feed)).forall { reading =>
        !reading.successful || JavaDuration.between(reading.at, now).compareTo(FeedAge) >= 0
      }
    }

    val pending = due.map(feed => feed -> Try(request(feed)))

    pending.foreach { case (feed, response) =>
      val post = response
        .flatMap(future => Try(future.get(FeedTimeout.toSeconds + 3, TimeUnit.SECONDS)))
        .filter(_.statusCode() == 200)
        .map(_.body())
        .filter(_.length <= MaxFeedSize)
        .flatMap(bytes => Try(latestPost(parsed(bytes))))

      post.failed.foreach { throwable =>
        response.foreach(_.cancel(true))
        logger.warn(s"Could not read the feed $feed: $throwable")
      }

      // A feed that fails keeps the post that was read before
      val previous = Option(readings.get(feed)).flatMap(_.post)
      readings.put(feed, Reading(now, post.isSuccess, post.toOption.flatten.orElse(previous)))
    }

    blogs.map { blog =>
      blog.copy(latest = blog.feed.flatMap(feed => Option(readings.get(feed))).flatMap(_.post))
    }
  }

  private def request(feed: String) =
    client.sendAsync(
      HttpRequest
        .newBuilder(URI.create(feed))
        .timeout(FeedTimeout)
        .header("User-Agent", "Mozilla/5.0 (compatible; feed reader)")
        .header("Accept", "application/atom+xml, application/rss+xml, application/xml, text/xml")
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofByteArray()
    )

  /** A feed comes from another site: it is read without any of the XML features that fetch other
    * files or expand entities.
    */
  private def parsed(bytes: Array[Byte]): Elem = {
    val factory = SAXParserFactory.newInstance()
    factory.setNamespaceAware(false)
    factory.setXIncludeAware(false)
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)

    XML.withSAXParser(factory.newSAXParser()).load(new ByteArrayInputStream(bytes))
  }

  /** The most recent entry of a feed, Atom (entry) or RSS (item). */
  def latestPost(feed: Node): Option[Post] =
    ((feed \\ "entry") ++ (feed \\ "item")).flatMap(post).sortBy(_.published).lastOption

  private def post(entry: Node): Option[Post] = {
    // Not the elements of other vocabularies that have the same name (media:title)
    def children(label: String): Seq[Node] =
      (entry \ label).filter(_.prefix == null)

    def text(label: String): Option[String] =
      children(label).headOption.map(_.text.trim).filter(_.nonEmpty)

    // Atom: <link rel="alternate" href="..."/>; RSS: <link>...</link>
    val links = children("link")
    val link =
      links
        .filter(link => Seq("", "alternate").contains(link \@ "rel"))
        .map(_ \@ "href")
        .find(_.nonEmpty)
        .orElse(links.map(_.text.trim).find(_.nonEmpty))

    for {
      rawTitle <- text("title")
      // A title can hold markup or entities written twice
      title <- Some(Jsoup.parse(rawTitle).text().trim).filter(_.nonEmpty)
      url <- link.map(withoutTracking).filter(isWebAddress)
      moment <- Seq("published", "updated", "pubDate", "date")
        .flatMap(text)
        .flatMap(moment)
        .headOption
    } yield {
      // A time given in UTC is the time of a server, not of the author: the day is then the one of
      // the site. Otherwise the day is the one the author wrote.
      val day =
        if (moment.getOffset == ZoneOffset.UTC) moment.atZoneSameInstant(SiteZone).toLocalDate
        else moment.toLocalDate

      Post(title, url, moment.toInstant, day)
    }
  }

  private val SiteZone = ZoneId.of("Europe/Zurich")

  // "2026-11-21T12:15:00-08:00" (Atom) or "Thu, 27 Nov 2025 05:40:54 +0000" (RSS)
  private def moment(string: String): Option[OffsetDateTime] =
    Try(OffsetDateTime.parse(string))
      .orElse(Try(OffsetDateTime.parse(string, DateTimeFormatter.RFC_1123_DATE_TIME)))
      .toOption

  private def isWebAddress(url: String): Boolean =
    Try(URI.create(url)).toOption.exists { uri =>
      Seq("http", "https").contains(uri.getScheme) && uri.getHost != null
    }

  // "?utm_source=rss&utm_medium=rss": what a feed adds to its links to count the visits
  private def withoutTracking(url: String): String =
    url.split("\\?", 2) match {
      case Array(base, query) =>
        val (parameters, fragment) = query.split("#", 2) match {
          case Array(parameters, fragment) => (parameters, "#" + fragment)
          case _                           => (query, "")
        }
        val kept = parameters.split("&").filterNot(_.startsWith("utm_")).filter(_.nonEmpty)

        base + (if (kept.isEmpty) "" else kept.mkString("?", "&", "")) + fragment
      case _ => url
    }
}
