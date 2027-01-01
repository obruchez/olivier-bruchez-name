package controllers

import models._
import models.PageGroup._
import models.about.{LifePrinciples, Profile, Worldview}
import models.blog.Posts
import models.lists._
import models.todo.{BooksToRead, MoviesToWatch, TripsToTake}

object Sitemap {
  // The titles of the pages are texts of the interface: "page.movies" is "Movies" or "Films"
  val home = Page("page.home", routes.Application.home)

  val profile = Page("page.profile", Profile, routes.Application.profile)
  val lifePrinciples =
    Page("page.lifeprinciples", LifePrinciples, routes.Application.lifePrinciples)
  val worldview = Page("page.worldview", Worldview, routes.Application.worldview)
  val greatStuff = Page("page.greatstuff", GreatStuff, routes.Application.greatStuff)

  val articles = Page("page.articles", Articles, routes.Application.articles)
  val ballets = Page("page.ballets", Ballets, routes.Application.ballets)
  val books = Page("page.books", Books, routes.Application.books)
  val comedyShows = Page("page.comedyshows", ComedyShows, routes.Application.comedyShows)
  val comics = Page("page.comics", Comics, routes.Application.comics)
  val concerts = Page("page.concerts", Concerts, routes.Application.concerts)
  val courses = Page("page.courses", Courses, routes.Application.courses)
  val crashes = Page("page.crashes", Crashes, routes.Application.crashes)
  val exhibitions = Page("page.exhibitions", Exhibitions, routes.Application.exhibitions)
  val hikes = Page("page.hikes", Hikes, routes.Application.hikes)
  val movies = Page("page.movies", Movies, routes.Application.movies)
  val operas = Page("page.operas", Operas, routes.Application.operas)
  val plays = Page("page.plays", Plays, routes.Application.plays)
  val podcasts = Page("page.podcasts", Podcasts, routes.Application.podcasts)
  val shows = Page("page.shows", Shows, routes.Application.shows)
  val trips = Page("page.trips", Trips, routes.Application.trips)

  val booksToRead = Page("page.bookstoread", BooksToRead, routes.Application.booksToRead)
  val moviesToWatch = Page("page.moviestowatch", MoviesToWatch, routes.Application.moviesToWatch)
  val tripsToTake = Page("page.tripstotake", TripsToTake, routes.Application.tripsToTake)

  val statistics = Page("page.statistics", routes.Application.statistics)
  val years = Page("page.years", routes.YearsController.index)

  val votes = Page("page.votes", Votes, routes.Application.votes)

  val lists = Page(
    "page.lists",
    routes.Application.lists,
    groupChildren = Seq(
      PageGroup(
        Seq(articles, books, comics, movies, podcasts, shows),
        label = Some(Label.Key("group.media"))
      ),
      PageGroup(
        Seq(ballets, comedyShows, concerts, exhibitions, operas, plays),
        label = Some(Label.Key("group.live"))
      ),
      PageGroup(Seq(hikes, trips), label = Some(Label.Key("group.outdoors"))),
      PageGroup(Seq(courses, crashes), label = Some(Label.Key("group.other")))
    )
  )

  val numbers = Page(
    "page.numbers",
    routes.Application.numbers,
    groupChildren = singlePageGroup(years, statistics)
  )

  val todo = Page(
    "page.todo",
    routes.Application.todo,
    groupChildren = singlePageGroup(booksToRead, moviesToWatch, tripsToTake)
  )

  val entombed = Page("page.entombed", routes.Application.entombed)
  val xblast = Page("page.xblast", routes.Application.xblast)

  val projects = Page(
    "page.projects",
    routes.Application.projects,
    groupChildren = singlePageGroup(entombed, xblast)
  )

  val pdfCv = Page("page.pdfcv", PdfCv, routes.Application.pdfCv)
  val wordCv = Page("page.wordcv", WordCv, routes.Application.wordCv)

  val cv = Page(
    "page.cv",
    routes.Application.cv,
    groupChildren = singlePageGroup(pdfCv, wordCv)
  )

  val about = Page(
    "page.about",
    routes.Application.about,
    groupChildren = singlePageGroup(profile, lifePrinciples, worldview, cv)
  )

  // Shown under the title of pages that have no introduction of their own
  val pageNotes: Map[Page, String] =
    Map(
      entombed -> "note.entombed",
      xblast -> "note.xblast",
      years -> "note.years",
      statistics -> "stats.description",
      cv -> "cv.description"
    )

  val blogroll = Page("page.blogroll", Blogroll, routes.Application.blogroll)

  val blog = Page(
    "page.blog",
    routes.Application.blogPosts,
    groupChildren = singlePageGroup(blogroll)
  )

  val contacts = Page("page.contacts", Contacts, routes.Application.contacts)

  val root = Page(
    label = Label.Fixed(""),
    path = "",
    groupChildren = singlePageGroup(
      home,
      blog,
      lists,
      numbers,
      todo,
      votes,
      projects,
      about,
      contacts
    )
  )

  val posts = Page(
    label = Label.Key("page.posts"),
    path = Posts.sourceUrl.toString,
    fetchables = Seq(Posts),
    groupChildren = Seq()
  )

  val seenOnTv = Page("page.seenontv", SeenOnTv, routes.Application.seenOnTv)

  // "Great stuff" is out of the menu until the document is more complete; the page itself still answers
  val nonRootPages = Seq(posts, seenOnTv, greatStuff)

  // The lists, with the name their texts are filed under: "item.movies" is what one item is called
  // ("Movie"), "next.movies" how the items without a date yet are introduced ("Currently watching")
  val listKeys: Map[Page, String] = Map(
    articles -> "articles",
    ballets -> "ballets",
    books -> "books",
    comedyShows -> "comedyshows",
    comics -> "comics",
    concerts -> "concerts",
    courses -> "courses",
    crashes -> "crashes",
    exhibitions -> "exhibitions",
    hikes -> "hikes",
    movies -> "movies",
    operas -> "operas",
    plays -> "plays",
    podcasts -> "podcasts",
    shows -> "shows",
    trips -> "trips"
  )

  /** What a single item of the list is called ("Movie"); the title of the page if it is no list. */
  def itemName(page: Page)(implicit language: Language): String =
    listKeys.get(page).fold(page.title)(key => Ui(s"item.$key"))

  // Lists whose images are not upright covers or posters: photos (landscape), artworks (square)
  val coverShapes: Map[Page, String] =
    Map(hikes -> "has-photos", trips -> "has-photos", podcasts -> "has-squares")

  def nextItemsTitle(page: Page)(implicit language: Language): String =
    listKeys.get(page).map(key => s"next.$key").filter(Ui.has).fold(Ui("next.default"))(Ui(_))

  /** The page of the sitemap at this path (the path of the page in English). */
  def pageByPath(path: String): Option[Page] = {
    def pageByUrl(pageToTest: Page): Option[Page] =
      if (pageToTest.path == path)
        Some(pageToTest)
      else if (pageToTest.children.isEmpty)
        None
      else
        (for {
          childPage <- pageToTest.children
          childPageByUrl <- pageByUrl(pageToTest = childPage)
        } yield childPageByUrl).headOption

    pageByUrl(root)
  }

  /** True if `page` is `section` itself, one of its descendants, or a page nested under one. */
  def inSection(section: Page, page: Page): Boolean =
    if (section == home)
      page.path == home.path
    else
      section.path == page.path ||
      page.path.startsWith(section.path + "/") ||
      section.children.exists(inSection(_, page))

  // The numbers of the yearly reviews and the current IMDb top 250 belong to no page of their own
  def fetchables: Seq[Fetchable] =
    (allPages.flatMap(_.fetchables) :+ Years :+ Vocabulary :+ CurrentTop250).distinct

  def allPages: Seq[Page] = {
    def currentAndChildren(page: Page): Seq[Page] =
      page +: page.children.flatMap(currentAndChildren)

    (currentAndChildren(root) ++ nonRootPages).distinct
  }

  // Lists feeding the "Lately" section of the home page
  val recentActivityPages =
    Seq(
      articles,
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
      trips,
      shows
    )

  // Lists whose items in progress (no date yet) are shown in the "Right now" section of the home page
  val rightNowPages = Seq(books, comics, movies, shows, courses)

  // Lists of events: an item without a date is something planned, not something in progress
  val eventPages = Seq(concerts, plays, operas, ballets, comedyShows, trips)

  // Lists whose items dated in the future are shown in the "Upcoming" section of the home page
  val upcomingPages = (recentActivityPages ++ eventPages :+ courses).distinct
}
