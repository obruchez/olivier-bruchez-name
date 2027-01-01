package models.statistics

import models.{Language, ListItem, Ui, Vocabulary}
import models.lists._
import org.joda.time.{Days, LocalDate}
import util.Date._

/** The entries of a year that left a mark.
  *
  * @param label
  *   "Best", or "Best play" and "Best musical" when a list is judged in two parts, in the language
  *   of the page
  * @param entries
  *   title and address
  * @param otherCount
  *   how many more entries have the same rating as the ones in `entries`
  */
case class Best(label: String, entries: Seq[(String, Option[String])], otherCount: Int)

/** What one list says about one year.
  *
  * @param change
  *   difference with the year before, when the comparison means something
  * @param notes
  *   what stands out, e.g. "72 at home, 6 at the cinema or elsewhere", in the language of the page
  * @param bests
  *   the entries that left a mark
  */
case class YearFigure(
    count: Int,
    change: Option[Int] = None,
    notes: Seq[String] = Seq(),
    bests: Seq[Best] = Seq()
)

/** The review of a year, drawn from the lists. */
object YearlyReview {
  // The first year with enough numbers: every movie has a rating from then on
  val FirstYear = 2007

  // Ratings are stored one point lower than they are written in the data (5.0 there is 4.0 here)
  private val MinimumBestRating = 5.0 - 1
  private val MaximumBestCount = 3
  private val MinimumMoviesByDirector = 3
  private val MaximumGenreCount = 3
  // Always counted, even when it is not one of the most seen genres
  private val AnimationGenre = "Animation"
  // A length, not a genre
  private val IgnoredGenres = Set("Short")
  private val LastParenthesis = """\(([^()]*)\)\s*$""".r

  def currentYear: Int = (new LocalDate).getYear

  /** The review worth pointing to: the one of the year in progress, or of the year just over in the
    * first weeks of a year, when the new one has little to show.
    */
  def featuredYear: Int = {
    val today = new LocalDate
    if (today.getMonthOfYear <= 2) today.getYear - 1 else today.getYear
  }

  /** Most recent first. */
  def years: Seq[Int] = (FirstYear to currentYear).reverse

  /** The entries of a year. Those still in progress or planned are left out. */
  def itemsOfYear(items: Seq[ListItem], year: Int): Seq[ListItem] =
    items.filter(item => !item.next && item.date.year.contains(year))

  /** @param items
    *   all the entries of a list, most recent first, with their addresses
    * @param withCompany
    *   says who the movies were seen with, and not only how many were seen with others
    */
  def figure(items: Seq[ListItem], year: Int, withCompany: Boolean = false)(implicit
      language: Language
  ): YearFigure = {
    // Oldest first: the order in which the year went
    val ofYear = itemsOfYear(items, year).reverse
    YearFigure(
      count = ofYear.size,
      change = change(
        year,
        itemsOfYear(items, _).size,
        firstYear = items.filterNot(_.next).flatMap(_.date.year).minOption
      ),
      notes = notes(ofYear, items, withCompany),
      bests = bests(ofYear)
    )
  }

  /** Whether a year without any entry is a gap in a list that is kept up: the list has entries the
    * year before or the year after. A list left alone for years does not say so every year.
    */
  def gap(items: Seq[ListItem], year: Int): Boolean = {
    val years = items.filterNot(item => item.next || item.upcoming).flatMap(_.date.year).toSet

    years(year - 1) || years(year + 1)
  }

  /** The difference with the year before. Not given for the year in progress, which is not over,
    * nor for the year the numbers start.
    */
  def change(year: Int, countOfYear: Int => Int, firstYear: Option[Int]): Option[Int] =
    if (year < currentYear && firstYear.exists(_ < year))
      Some(countOfYear(year) - countOfYear(year - 1))
    else
      None

  // Plays and musicals are judged apart, so that a musical does not hide the best play of the year
  private def bests(ofYear: Seq[ListItem])(implicit language: Language): Seq[Best] = {
    val (musicals, others) = ofYear.partition {
      case play: Play => play.musical
      case _          => false
    }

    if (musicals.nonEmpty)
      Seq(
        best("review.best.play", others),
        best("review.best.musical", musicals)
      ).flatten
    else
      best("review.best", ofYear).toSeq
  }

  // Only what really left a mark: the entries with the highest rating of the year, if that rating
  // is high enough. The first ones of the year are named, the others counted.
  // "Favorite" for one entry, "Favorites" for several: the label is a text of the interface
  private def best(label: String, ofYear: Seq[ListItem])(implicit
      language: Language
  ): Option[Best] = {
    val rated = ofYear.flatMap(item => rating(item).map(item -> _))

    rated.map(_._2).maxOption.filter(_ >= MinimumBestRating).map { highest =>
      val best = rated.filter(_._2 == highest).map(_._1)

      Best(
        Ui.count(label, best.size),
        best.take(MaximumBestCount).map(item => title(item) -> item.itemUrl),
        math.max(0, best.size - MaximumBestCount)
      )
    }
  }

  private def rating(item: ListItem): Option[Double] =
    item match {
      case ballet: Ballet         => ballet.rating
      case book: Book             => book.rating
      case comedyShow: ComedyShow => comedyShow.rating
      case concert: Concert       => concert.rating
      case exhibition: Exhibition => exhibition.rating
      case movie: Movie           => movie.rating
      case opera: Opera           => opera.rating
      case play: Play             => play.rating
      case _                      => None
    }

  // Shorter than in the lists: the place and the author are left out
  private def title(item: ListItem)(implicit language: Language): String =
    item match {
      case ballet: Ballet         => Ballet.summary(ballet.company, ballet.pieces)
      case book: Book             => book.title
      case comedyShow: ComedyShow =>
        comedyShow.name
          .orElse(comedyShow.group)
          .getOrElse(comedyShow.comedians.mkString(", "))
      case concert: Concert =>
        Musician.musiciansSummary(concert.band, concert.musicians, concert.event)
      case exhibition: Exhibition =>
        // "Permanent exhibition" alone says nothing: the museum is the name
        if (exhibition.name.equalsIgnoreCase("Permanent exhibition"))
          exhibition.museum.takeWhile(_ != ',').trim
        else
          exhibition.name
      case movie: Movie => movie.title
      case opera: Opera => opera.name
      case play: Play   => play.name
      case _            => org.jsoup.Jsoup.parse(item.shortRepresentation.htmlString).text()
    }

  private def notes(ofYear: Seq[ListItem], items: Seq[ListItem], withCompany: Boolean)(implicit
      language: Language
  ): Seq[String] = {
    val movies = ofYear.collect { case movie: Movie => movie }
    val allMovies = items.collect { case movie: Movie if !movie.next => movie }
    val concerts = ofYear.collect { case concert: Concert => concert }
    val plays = ofYear.collect { case play: Play => play }
    val trips = ofYear.collect { case trip: Trip => trip }

    Seq(
      Option(movies).filter(_.nonEmpty).flatMap(moviePlaces),
      Option(movies).filter(_.nonEmpty).flatMap(movieCompany(_, detailed = withCompany)),
      Option(movies).filter(_.nonEmpty).flatMap(moviesSeenBefore(_, allMovies)),
      Option(movies).filter(_.nonEmpty).flatMap(movieGenres),
      Option(movies).filter(_.nonEmpty).flatMap(movieDirectors),
      Option(movies).filter(_.nonEmpty).flatMap(moviesOfTop250),
      Option(concerts).filter(_.nonEmpty).map(concertPlaces),
      Option(plays).filter(_.nonEmpty).flatMap(musicals),
      Option(trips)
        .filter(_.nonEmpty)
        .map(trips => (tripNights(trips).toSeq ++ tripsAbroad(trips).toSeq).mkString(", "))
        .filter(_.nonEmpty)
    ).flatten
  }

  // "72 at home, 6 at the cinema or elsewhere"
  private def moviePlaces(movies: Seq[Movie])(implicit language: Language): Option[String] = {
    val home = movies.count(_.theater == Right(Home))
    val planes = movies.count(_.onPlane)
    val known =
      movies.count(movie => movie.theater.isRight || movie.theater.left.exists(_.nonEmpty))
    val elsewhere = known - home - planes

    val parts = Seq(
      Option(home).filter(_ > 0).map(Ui("review.movies.home", _)),
      Option(elsewhere).filter(_ > 0).map(Ui("review.movies.elsewhere", _)),
      Option(planes).filter(_ > 0).map(Ui("review.movies.plane", _))
    ).flatten

    // Said only when it is known for every movie of the year
    Option(parts.mkString(", ")).filter(_ => known == movies.size && parts.size > 1)
  }

  // "7 by Paul Thomas Anderson, 6 by Darren Aronofsky"
  private def movieDirectors(movies: Seq[Movie])(implicit language: Language): Option[String] = {
    val directors = movies.flatMap(_.director.split("[,&]")).map(_.trim).filter(_.nonEmpty)
    val mostSeen =
      byCount(directors).filter(_._2 >= MinimumMoviesByDirector).map { case (director, count) =>
        Ui("review.movies.by", count, director)
      }

    Option(mostSeen.mkString(", ")).filter(_.nonEmpty)
  }

  // "Drama (36), Comedy (29), Adventure (13), Animation (9)": the most seen genres, then animation.
  // A movie has up to three genres, so the counts add up to more than the movies of the year.
  private def movieGenres(movies: Seq[Movie])(implicit language: Language): Option[String] = {
    val genres = byCount(movies.flatMap(_.genres).filterNot(IgnoredGenres.contains))
    val mostSeen = genres.take(MaximumGenreCount)
    val animation = genres.filter(_._1 == AnimationGenre).filterNot(mostSeen.contains)

    // The genres are named as IMDb names them; the interface texts may give them another name
    def name(genre: String): String =
      Option(s"genre.$genre").filter(Ui.has).fold(genre)(Ui(_))

    Option(
      (mostSeen ++ animation)
        .map { case (genre, count) => s"${name(genre)} ($count)" }
        .mkString(", ")
    )
      .filter(_.nonEmpty)
  }

  // "6 from the IMDb top 250": the movies that were in the list when they were seen
  private def moviesOfTop250(movies: Seq[Movie])(implicit language: Language): Option[String] =
    Option(movies.count(_.top250.nonEmpty))
      .filter(_ > 0)
      .map(Ui("review.movies.top250", _))

  // "9 seen before": the movies that are already in the list at an earlier date, found by their
  // IMDb address. A movie seen before the list started, or not written down, is not counted.
  private def moviesSeenBefore(movies: Seq[Movie], allMovies: Seq[Movie])(implicit
      language: Language
  ): Option[String] = {
    // "Première Partie" in "Nos Meilleures Années (Première Partie)"
    def part(movie: Movie): Option[String] =
      LastParenthesis.findFirstMatchIn(movie.title).map(_.group(1).toLowerCase)

    // Two parts of one movie, seen on two days, are one viewing
    def otherPart(one: Movie, other: Movie): Boolean =
      part(one).exists(mine => part(other).exists(_ != mine))

    // The list is most recent first: what comes after a movie was seen before it
    val seenBefore = allMovies.tails.count {
      case movie +: older if movies.exists(_ eq movie) =>
        movie.imdbId.exists { mine =>
          older.exists(other =>
            other.imdbId.contains(mine) && other.date != movie.date && !otherPart(movie, other)
          )
        }
      case _ => false
    }

    Option(seenBefore).filter(_ > 0).map(Ui.count("review.movies.seenbefore", _))
  }

  // "39 alone, 25 with others" for a year with tags; who the others are ("39 alone, 14 with wife
  // and son, 7 with wife") is said only on request
  private def movieCompany(movies: Seq[Movie], detailed: Boolean)(implicit
      language: Language
  ): Option[String] = {
    // "wife" in the data: "wife" or "ma femme" on the page
    def name(role: String): String =
      Option(s"review.role.$role").filter(Ui.has).fold(role)(Ui(_))

    val known = movies.filter(_.company.nonEmpty)
    val alone = known.count(_.company == Seq("alone"))

    val companies =
      if (detailed)
        // The people a movie was seen with, as one text; empty for a movie seen alone
        byCount(known.map { movie =>
          movie.company.map(name) match {
            case _ if movie.company == Seq("alone") => ""
            case Seq(one)                           => one
            case init :+ last => s"${init.mkString(", ")} ${Ui("review.and")} $last"
          }
        }).map {
          case ("", count)     => Ui("review.company.alone", count)
          case (people, count) => Ui("review.company.with", count, people)
        }
      else
        Seq(
          Option(alone).filter(_ > 0).map(Ui("review.company.alone", _)),
          Option(known.size - alone).filter(_ > 0).map(Ui("review.company.others", _))
        ).flatten
    val unknown = movies.count(_.company.isEmpty)

    Option(
      (companies ++ Option(unknown).filter(_ > 0).map(Ui.count("review.company.unknown", _)))
        .mkString(", ")
    )
      // A year where the company of most movies is not known (the older years) says nothing
      .filter(_ => companies.nonEmpty && known.size * 2 >= movies.size)
  }

  // "Cully Jazz Festival (4), Geneva (3)": the festival when there is one, the city otherwise
  private def concertPlaces(concerts: Seq[Concert])(implicit language: Language): String =
    byCount(
      concerts.map(concert =>
        concert.event.getOrElse(Vocabulary.word(Vocabulary.Place, city(concert.location)))
      )
    )
      .map { case (place, count) => if (count > 1) s"$place ($count)" else place }
      .mkString(", ")

  // "8 plays, 2 musicals": said only for a year with musicals
  private def musicals(plays: Seq[Play])(implicit language: Language): Option[String] = {
    val musicals = plays.count(_.musical)
    val others = plays.size - musicals

    val parts = Seq(
      Option(others).filter(_ > 0).map(Ui.count("review.plays", _)),
      Option(musicals).filter(_ > 0).map(Ui.count("review.musicals", _))
    ).flatten

    Option(parts.mkString(", ")).filter(_ => musicals > 0)
  }

  // "Le Bourg, Lausanne, Switzerland", "House of Blues, New Orleans, LA, USA"
  private def city(location: String): String = {
    val parts = location.split(",").map(_.trim).filter(_.nonEmpty).toSeq
    // The country, and before it the state or province, written as a code
    val beforeCountry = parts.dropRight(1)
    val withoutState =
      if (beforeCountry.lastOption.exists(_.matches("[A-Z]{2}"))) beforeCountry.dropRight(1)
      else beforeCountry

    withoutState.lastOption.orElse(parts.lastOption).getOrElse(location)
  }

  // "32 nights away"
  private def tripNights(trips: Seq[Trip])(implicit language: Language): Option[String] = {
    val nights = trips.flatMap { trip =>
      for {
        from <- localDate(trip.from.isoString)
        to <- localDate(trip.to.isoString)
      } yield Days.daysBetween(from, to).getDays
    }.sum

    Option(nights).filter(_ > 0).map(Ui.count("review.nights", _))
  }

  // "4 abroad": a trip counts as soon as one of its places is in another country
  private def tripsAbroad(trips: Seq[Trip])(implicit language: Language): Option[String] =
    Option(trips.count(trip => countries(trip.place).exists(_ != "Switzerland")))
      .filter(_ > 0)
      .map(Ui("review.abroad", _))

  // "Basel, Switzerland / Europa-Park (Rust), Germany", "Croatia / Venice, Italy", "Iceland"
  private def countries(place: String): Seq[String] = {
    val places = place.split("/").map(_.trim).filter(_.nonEmpty).toSeq
    val afterCommas = places.filter(_.contains(",")).map(_.split(",").last.trim)

    // Without a comma anywhere, the place is the country itself
    if (afterCommas.nonEmpty) afterCommas else places
  }

  private def localDate(isoString: String): Option[LocalDate] =
    Option(isoString)
      .filter(_.length == 10)
      .flatMap(string => scala.util.Try(LocalDate.parse(string)).toOption)

  // Most frequent first, then in alphabetical order
  private def byCount(strings: Seq[String]): Seq[(String, Int)] =
    strings.groupBy(identity).toSeq.map { case (string, all) => string -> all.size }.sortBy {
      case (string, count) => (-count, string)
    }
}
