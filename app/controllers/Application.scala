package controllers

import actors.Cache
import models.about.{LifePrinciples, Profile, Worldview}
import models.blog.Posts
import models.ListItems._
import models.lists._
import util.Date._
import models.statistics.{Statistics, YearlyReview}
import models.todo.{BooksToRead, MoviesToWatch, TripsToTake}
import models._
import play.api.mvc._

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

object Application

class Application @Inject() (implicit
    ec: ExecutionContext,
    val controllerComponents: ControllerComponents
) extends BaseController
    with LanguageSupport {
  private def cacheables(pages: Seq[Page]): Future[Seq[(Page, Cacheable)]] =
    Future.sequence(
      for {
        page <- pages
        fetchable <- page.fetchables.headOption
      } yield Cache.get(fetchable).map(page -> _)
    )

  // Latest items of all the lists, most recent first. Lists that grow fast (podcasts, movies) would
  // otherwise crowd out the others, hence the limit per list.
  private def lately(count: Int, maxPerList: Int): Future[Seq[(Page, ListItem)]] =
    cacheables(Sitemap.recentActivityPages).map { recentActivity =>
      recentActivity
        .flatMap { case (page, cacheable) =>
          cacheable.listItems.filterNot(_.next).take(maxPerList).withUrls(page).map(page -> _)
        }
        .sortBy(_._2.date.yyyymmddString)(using Ordering[String].reverse)
        .take(count)
    }

  // The home page stays short on a day when a lot happened over the years
  private val OnThisDayCount = 8

  // The home page shows the blogs of the blogroll that are alive: at most this many, the latest ones
  private val BlogrollPostsCount = 5

  def home = Action.async { implicit request =>
    for {
      // The latest entry of each list, unless the list has been left alone for a year
      latest <- lately(count = Int.MaxValue, maxPerList = 1)
      rightNowActivity <- cacheables(Sitemap.rightNowPages)
      upcomingActivity <- cacheables(Sitemap.upcomingPages)
      posts <- Cache.get(Posts)
      everyList <- cacheables(YearlyReviews.listPages)
      blogroll <- Cache.get(Blogroll)
      books <- Cache.get(Books)
      quotes <- Quotes.all(books)
    } yield {
      val rightNow =
        rightNowActivity
          .map { case (page, cacheable) =>
            page -> cacheable.listItems.filter(item => item.next && !item.upcoming).reverse
          }
          .filter(_._2.nonEmpty)

      // What is planned, soonest first; events without a date yet come last
      val upcoming =
        upcomingActivity
          .flatMap { case (page, cacheable) =>
            cacheable.listItems
              .filter(item => item.upcoming || (item.next && Sitemap.eventPages.contains(page)))
              .map(page -> _)
          }
          .sortBy { case (_, item) => if (item.noDate) "9999" else item.date.yyyymmddString }
          .map { case (page, item) => (page, ItemTitles.title(item), ItemTitles.date(item)) }

      val oneYearAgo = java.time.LocalDate.now.minusYears(1).toString
      val blogrollPosts =
        blogroll.latestPosts
          .filter(_._2.day.toString >= oneYearAgo)
          .take(BlogrollPostsCount)
      val lately =
        latest
          .filter(_._2.date.yyyymmddString >= oneYearAgo)
          .map { case (page, item) => (page, item, ItemTitles.title(item), ItemTitles.date(item)) }

      // What was read, seen or heard on the same day of an earlier year, most recent first
      val today = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Zurich"))
      val monthAndDay = today.toString.drop(4)
      val onThisDay =
        everyList
          .flatMap { case (page, cacheable) =>
            cacheable.listItems.withUrls(page).filterNot(_.next).map(page -> _)
          }
          .filter { case (_, item) =>
            val date = item.date.yyyymmddString
            date.length == 10 && date.endsWith(monthAndDay) && date < today.toString
          }
          .sortBy(_._2.date.yyyymmddString)(using Ordering[String].reverse)
          .take(OnThisDayCount)
          .map { case (page, item) => (page, item, ItemTitles.title(item)) }

      Ok(
        views.html.home(
          rightNow,
          upcoming,
          lately,
          posts.listItems.take(5),
          onThisDay,
          YearlyReview.featuredYear,
          blogrollPosts,
          Quotes.ofTheDay(quotes)
        )
      )
    }
  }

  // Atom feed of the same selection as the "Lately" section of the home page, only longer. There is
  // one feed, in English, whatever the language of the page it is linked from.
  def feed = Action.async { (request: Request[AnyContent]) =>
    implicit val language: Language = Language.English

    lately(count = 50, maxPerList = 10).map { items =>
      def atomDate(item: ListItem): String = {
        val iso = item.date.isoString
        (if (iso.length == 10) iso else (iso + "-01-01").take(10)) + "T12:00:00Z"
      }

      val xml =
        <feed xmlns="http://www.w3.org/2005/Atom">
          <title>Olivier Bruchez: lately</title>
          <id>{absoluteUrl(request, "/")}</id>
          <link href={absoluteUrl(request, "/")}/>
          <link rel="self" href={absoluteUrl(request, routes.Application.feed.url)}/>
          <author><name>Olivier Bruchez</name></author>
          <updated>{
          items.headOption.fold("1970-01-01T00:00:00Z")(item => atomDate(item._2))
        }</updated>
          {
          items.map { case (page, item) =>
            val url = absoluteUrl(request, item.itemUrl.getOrElse(page.path))
            val kind = Sitemap.itemName(page)
            // As on the home page: what the entry is, then what places it
            val title = ItemTitles.title(item)
            val detail = title.detail.fold("")(" \u00b7 " + _)
            <entry>
              <title>{HtmlContent.typographic(s"$kind: ${title.main}$detail")}</title>
              <id>{url}</id>
              <link href={url}/>
              <updated>{atomDate(item)}</updated>
              <category term={page.title}/>
            </entry>
          }
        }
        </feed>

      Ok("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + xml.toString)
        .as("application/atom+xml; charset=utf-8")
    }
  }

  def profile = Action.async { implicit request =>
    Cache.get(Profile).map(profile => Ok(views.html.profile(profile)))
  }

  def about = Action.async { implicit request =>
    Page.summariesFromPages(Sitemap.about.children).map { summaries =>
      Ok(views.html.menu(Sitemap.about, summaries))
    }
  }

  def lifePrinciples = Action.async { implicit request =>
    Cache.get(LifePrinciples).map(lifePrinciples => Ok(views.html.lifeprinciples(lifePrinciples)))
  }

  def worldview = Action.async { implicit request =>
    Cache.get(Worldview).map(worldview => Ok(views.html.worldview(worldview)))
  }

  def lists = Action.async { implicit request =>
    Page.summariesFromPages(Sitemap.lists.children).map { summaries =>
      Ok(views.html.menu(Sitemap.lists, summaries))
    }
  }

  def numbers = Action { (request: Request[AnyContent]) =>
    Ok(views.html.menu(Sitemap.numbers, Map.empty)(using Language.of(request)))
  }

  def todo = Action.async { implicit request =>
    Page.summariesFromPages(Sitemap.todo.children).map { summaries =>
      Ok(views.html.menu(Sitemap.todo, summaries))
    }
  }

  // The lists used to live under "Lifelogging"
  def lifelogging = Action { (request: Request[AnyContent]) =>
    MovedPermanently(Language.of(request).url(routes.Application.lists))
  }

  def articles = Action.async { implicit request =>
    Cache.get(Articles).map(articles => Ok(views.html.articles(articles)))
  }

  def ballets = Action.async { implicit request =>
    Cache.get(Ballets).map(ballets => Ok(views.html.ballets(ballets)))
  }

  def books = Action.async { implicit request =>
    for {
      books <- Cache.get(Books)
      quotes <- Quotes.all(books)
    } yield Ok(views.html.books(books, Quotes.ofTheDay(quotes)))
  }

  def comedyShows = Action.async { implicit request =>
    Cache.get(ComedyShows).map(comedyShows => Ok(views.html.comedyshows(comedyShows)))
  }

  def comics = Action.async { implicit request =>
    Cache.get(Comics).map(comics => Ok(views.html.comics(comics)))
  }

  def concerts = Action.async { implicit request =>
    Cache.get(Concerts).map(concerts => Ok(views.html.concerts(concerts)))
  }

  def courses = Action.async { implicit request =>
    Cache.get(Courses).map(courses => Ok(views.html.courses(courses)))
  }

  def crashes = Action.async { implicit request =>
    Cache.get(Crashes).map(crashes => Ok(views.html.crashes(crashes)))
  }

  def exhibitions = Action.async { implicit request =>
    Cache.get(Exhibitions).map(exhibitions => Ok(views.html.exhibitions(exhibitions)))
  }

  def hikes = Action.async { implicit request =>
    Cache.get(Hikes).map(hikes => Ok(views.html.hikes(hikes)))
  }

  def movies = Action.async { implicit request =>
    for {
      movies <- Cache.get(Movies)
      top250 <- Cache.get(CurrentTop250)
    } yield Ok(views.html.movies(movies, top250))
  }

  def operas = Action.async { implicit request =>
    Cache.get(Operas).map(operas => Ok(views.html.operas(operas)))
  }

  def plays = Action.async { implicit request =>
    Cache.get(Plays).map(plays => Ok(views.html.plays(plays)))
  }

  def podcasts = Action.async { implicit request =>
    Cache.get(Podcasts).map(podcasts => Ok(views.html.podcasts(podcasts)))
  }

  def shows = Action.async { implicit request =>
    Cache.get(Shows).map(shows => Ok(views.html.shows(shows)))
  }

  def trips = Action.async { implicit request =>
    Cache.get(Trips).map(trips => Ok(views.html.trips(trips)))
  }

  def statistics = Action.async { implicit request =>
    for {
      ballets <- Cache.get(Ballets)
      books <- Cache.get(Books)
      comedyShows <- Cache.get(ComedyShows)
      comics <- Cache.get(Comics)
      concerts <- Cache.get(Concerts)
      exhibitions <- Cache.get(Exhibitions)
      hikes <- Cache.get(Hikes)
      movies <- Cache.get(Movies)
      operas <- Cache.get(Operas)
      plays <- Cache.get(Plays)
      podcasts <- Cache.get(Podcasts)
      shows <- Cache.get(Shows)
      trips <- Cache.get(Trips)
      top250 <- Cache.get(CurrentTop250)
      statistics = Statistics(
        ballets,
        books,
        comedyShows,
        comics,
        concerts,
        exhibitions,
        hikes,
        movies,
        operas,
        plays,
        podcasts,
        shows,
        trips,
        top250
      )
    } yield Ok(views.html.statistics(statistics))
  }

  // A page shown as it is written in both languages (a list of titles and names): only its frame, the
  // introduction and the section headings, is in the language of the page
  private def framed(
      page: Page,
      introductions: Localized[Introduction],
      content: HtmlContent,
      written: Language
  )(implicit language: Language): Result = {
    val introduction = introductions.in(language)

    Ok(
      views.html.markdown(
        page,
        introduction.map(_.value),
        Vocabulary.headings(content, written),
        foreign = Some(written).filter(_ != language),
        ownIntroduction = introduction.exists(_.foreignTo(language).isEmpty)
      )
    )
  }

  def greatStuff = Action.async { implicit request =>
    Cache.get(GreatStuff) map { greatStuff =>
      val language = Language.of(request)
      val content = greatStuff.contents.in(language)

      Ok(
        views.html.markdown(
          Sitemap.greatStuff,
          greatStuff.introduction,
          content.map(_.value).getOrElse(HtmlContent.fromNonHtmlString("")),
          foreign = content.flatMap(_.foreignTo(language)),
          automatic = content.exists(_.automatic)
        )
      )
    }
  }

  def seenOnTv = Action.async { implicit request =>
    Cache.get(SeenOnTv) map { seenOnTv =>
      framed(Sitemap.seenOnTv, seenOnTv.introductions, seenOnTv.content, SeenOnTv.language)
    }
  }

  def votes = Action.async { implicit request =>
    Cache.get(Votes) map { votes =>
      val language = Language.of(request)
      val content = votes.contents.in(language)

      Ok(
        views.html.markdown(
          Sitemap.votes,
          votes.introduction,
          content.map(_.value).getOrElse(HtmlContent.fromNonHtmlString("")),
          foreign = content.flatMap(_.foreignTo(language)),
          automatic = content.exists(_.automatic)
        )
      )
    }
  }

  def booksToRead = Action.async { implicit request =>
    Cache.get(BooksToRead) map { booksToRead =>
      framed(
        Sitemap.booksToRead,
        booksToRead.introductions,
        booksToRead.content,
        BooksToRead.language
      )
    }
  }

  def moviesToWatch = Action.async { implicit request =>
    Cache.get(MoviesToWatch) map { moviesToWatch =>
      framed(
        Sitemap.moviesToWatch,
        moviesToWatch.introductions,
        moviesToWatch.content,
        MoviesToWatch.language
      )
    }
  }

  def tripsToTake = Action.async { implicit request =>
    Cache.get(TripsToTake) map { tripsToTake =>
      framed(
        Sitemap.tripsToTake,
        tripsToTake.introductions,
        tripsToTake.content,
        TripsToTake.language
      )
    }
  }

  // There used to be a page with just the two links
  def projects = Action { (request: Request[AnyContent]) =>
    Ok(views.html.menu(Sitemap.projects, Map.empty)(using Language.of(request)))
  }

  // The games used to live under /projects; what follows the address (?...) is kept
  def movedGame(game: String) = Action { (request: Request[AnyContent]) =>
    val page = if (game == "xblast") routes.Application.xblast else routes.Application.entombed
    val query = Some(request.rawQueryString).filter(_.nonEmpty).fold("")("?" + _)

    MovedPermanently(Language.of(request).url(page) + query)
  }

  def entombed = Action { (request: Request[AnyContent]) =>
    Ok(views.html.entombed()(using Language.of(request)))
  }

  def xblast = Action { (request: Request[AnyContent]) =>
    Ok(views.html.xblast()(using Language.of(request)))
  }

  def cv = Action.async { implicit request =>
    for {
      pdfCv <- Cache.get(PdfCv)
      wordCv <- Cache.get(WordCv)
    } yield Ok(
      views.html.cv(
        pdfSize = pdfCv.binaryContent.content.length,
        wordSize = wordCv.binaryContent.content.length
      )
    )
  }

  def pdfCv = Action.async { implicit request =>
    Cache.get(PdfCv) map { pdfCv =>
      // "inline": shown by the browser, with a proper name if the visitor then saves it
      Ok(pdfCv.binaryContent.content)
        .as(pdfCv.binaryContent.fileType.mimeType)
        .withHeaders(CONTENT_DISPOSITION -> s"""inline; filename="${PdfCv.DownloadFilename}"""")
    }
  }

  def wordCv = Action.async { implicit request =>
    Cache.get(WordCv) map { wordCv =>
      Ok(wordCv.binaryContent.content)
        .as(wordCv.binaryContent.fileType.mimeType)
        .withFilename(WordCv.DownloadFilename)
    }
  }

  def blogPosts = Action.async { implicit request =>
    Cache.get(Posts) map { posts =>
      Ok(views.html.blogPosts(Sitemap.blog, posts.listItems))
    }
  }

  def blogroll = Action.async { implicit request =>
    Cache.get(Blogroll).map(blogroll => Ok(views.html.blogroll(blogroll)))
  }

  def contacts = Action.async { implicit request =>
    Cache.get(Contacts).map(contacts => Ok(views.html.contacts(contacts)))
  }

  // The page used to be /contacts
  def movedContacts = Action { (request: Request[AnyContent]) =>
    MovedPermanently(Language.of(request).url(routes.Application.contacts))
  }

  // Forces a refresh of all the data; only enabled when reload.token is configured
  def reload(token: Option[String]) = Action {
    util.Configuration.string("reload.token").filter(_.nonEmpty) match {
      case Some(expected) if token.contains(expected) =>
        actors.Master.forceFetch()
        Redirect(routes.Application.home)
      case _ =>
        NotFound
    }
  }

  def robots = Action { (request: Request[AnyContent]) =>
    Ok(
      s"User-agent: *\nAllow: /\nDisallow: /reload\nDisallow: /pictures/\n\nSitemap: ${absoluteUrl(request, "/sitemap.xml")}\n"
    )
  }

  def sitemapXml = Action.async { (request: Request[AnyContent]) =>
    Cache.get(Posts).map { posts =>
      val pagePaths = Sitemap.root.children.flatMap(page => page +: page.children).map(_.path)
      val yearPaths = models.statistics.YearlyReview.years.map(routes.YearsController.year(_).url)
      val paths = (pagePaths ++ yearPaths ++ posts.listItems.map(_.url)).distinct
      // A page is listed once per language, each time with the addresses of all its versions
      val xml =
        <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">
          {
          paths.flatMap { path =>
            if (Language.hasLanguages(path))
              Language.values.toSeq.map { language =>
                <url>
                  <loc>{absoluteUrl(request, language.url(path))}</loc>
                  {
                  Language.values.toSeq.map(version =>
                    <xhtml:link rel="alternate" hreflang={version.code} href={
                      absoluteUrl(request, version.url(path))
                    }/>
                  )
                }
                </url>
              }
            else
              Seq(<url><loc>{absoluteUrl(request, path)}</loc></url>)
          }
        }
        </urlset>

      Ok("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + xml.toString).as("application/xml")
    }
  }

  private def absoluteUrl(request: RequestHeader, path: String): String =
    s"https://${request.host}$path"

  implicit class ResultOps(result: Result) {
    def withFilename(filename: String): Result =
      result.withHeaders(CONTENT_DISPOSITION -> s"""attachment; filename="$filename"""")
  }
}
