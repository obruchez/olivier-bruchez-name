package models.statistics

import models.{CurrentTop250, ListItem}
import models.lists._
import org.joda.time.{DateTimeFieldType, Partial}
import util.Date._

import scala.util.Try

case class MinAvgMax(min: Double, avg: Double, max: Double)

object MinAvgMax {
  def apply(values: Seq[Double]): MinAvgMax =
    MinAvgMax(min = values.min, avg = values.sum / values.size.toDouble, max = values.max)
}

case class Statistics(
    ballets: Ballets,
    books: Books,
    comedyShows: ComedyShows,
    comics: Comics,
    concerts: Concerts,
    exhibitions: Exhibitions,
    hikes: Hikes,
    movies: Movies,
    operas: Operas,
    plays: Plays,
    podcasts: Podcasts,
    shows: Shows,
    trips: Trips,
    top250: CurrentTop250
) {
  def mostReadComicSeries: Seq[(Int, String)] =
    sortedValuesWithLabels(comics.listItems.flatMap(_.series).filter(_.nonEmpty))

  def comicYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(comics.listItems)

  def mostVisitedMuseums: Seq[(Int, String)] =
    sortedValuesWithLabels(exhibitions.listItems.map(_.museum).filter(_.nonEmpty))

  def exhibitionRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(exhibitions.listItems.flatMap(_.rating))

  def exhibitionRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(exhibitions.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def exhibitionYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(exhibitions.listItems)

  def hikeYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(hikes.listItems)

  // A season counts once it has been watched to the end
  private def watchedSeasons: Seq[Show] = shows.listItems.filterNot(_.next)

  // The shows by number of seasons. A season watched twice counts twice, as in the list.
  def mostWatchedShows: Seq[(Int, String)] =
    sortedValuesWithLabels(watchedSeasons.map(_.name))

  /** The shows by number of episodes. A season watched twice counts twice, as in the list. */
  def mostWatchedShowsByEpisodes: Seq[(Int, String)] =
    showTotals(_.episodes)

  /** The shows by hours spent watching them, rounded. */
  def mostWatchedShowsByHours: Seq[(Int, String)] =
    showTotals(_.minutes)
      .map { case (minutes, name) => math.round(minutes / 60.0).toInt -> name }
      .filter(_._1 > 0)

  private def showTotals(value: Show => Option[Int]): Seq[(Int, String)] =
    watchedSeasons
      .groupBy(_.name)
      .toSeq
      .map { case (name, seasons) => seasons.flatMap(value).sum -> name }
      .filter(_._1 > 0)
      .sortBy { case (total, name) => (-total, name) }

  def showYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(shows.listItems)

  def tripYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(trips.listItems)

  def mostSeenBalletCompanies: Seq[(Int, String)] = {
    val companies = ballets.listItems.flatMap(_.company)
    sortedValuesWithLabels(companies)
  }

  def mostSeenBalletChoreographers: Seq[(Int, String)] = {
    val choreographers = ballets.listItems.flatMap(_.pieces.flatMap(_.choreographers).distinct)
    sortedValuesWithLabels(personsFromRawList(choreographers))
  }

  def balletRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(ballets.listItems.flatMap(_.rating))

  def balletRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(ballets.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def balletYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(ballets.listItems)

  def mostReadBookAuthors: Seq[(Int, String)] = {
    val authors = books.listItems.map(_.author)
    sortedValuesWithLabels(personsFromRawList(authors))
  }

  def bookRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(books.listItems.flatMap(_.rating))

  def bookRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(books.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def bookYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(books.listItems)

  def mostSeenComedians: Seq[(Int, String)] = {
    val comedians = comedyShows.listItems.flatMap { comedyShow =>
      if (comedyShow.comedians.nonEmpty) comedyShow.comedians else comedyShow.group.toSeq
    }
    sortedValuesWithLabels(personsFromRawList(comedians))
  }

  def mostVisitedComedyVenues: Seq[(Int, String)] = {
    val venues = comedyShows.listItems.map(_.location).filterNot(_.isEmpty)
    sortedValuesWithLabels(venues)
  }

  def comedyShowRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(comedyShows.listItems.flatMap(_.rating))

  def comedyShowRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(comedyShows.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def comedyShowYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(comedyShows.listItems)

  def mostSeenConcertArtists(mainMusiciansOnly: Boolean): Seq[(Int, String)] = {
    val artists =
      concerts.listItems.filterNot(_.concertType == Soundcheck).flatMap { concert =>
        if (concert.musicians.size == 1) {
          concert.musicians.map(_.name)
        } else if (mainMusiciansOnly) {
          val mainMusicians = concert.musicians.filter(_.main).map(_.name)

          concert.band match {
            case Some(band) if mainMusicians.isEmpty =>
              // No main musician + band available => return band instead
              Seq(band)
            case _ =>
              mainMusicians
          }
        } else {
          concert.musicians.map(_.name)
        }
      }

    sortedValuesWithLabels(personsFromRawList(artists))
  }

  def mostVisitedConcertVenues: Seq[(Int, String)] = {
    import util.Date._

    val normalizedName = Map(
      "Casino Barrière, Montreux, Switzerland" -> "Casino, Montreux, Switzerland"
    )

    // Count a venue at most once for a given day
    val concertVenues =
      concerts.listItems
        .map(c => (c.location, c.date.yyyymmddString))
        .distinct
        .map(_._1)
        .filterNot(_.isEmpty)
        .map(location => normalizedName.getOrElse(location, location))

    sortedValuesWithLabels(concertVenues)
  }

  def concertRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(concerts.listItems.flatMap(_.rating))

  def concertRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(concerts.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def concertYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(concerts.listItems)

  def mostSeenMovieDirectors: Seq[(Int, String)] = {
    val directors = movies.listItems.map(_.director)
    sortedValuesWithLabels(personsFromRawList(directors))
  }

  def mostSeenMovies: Seq[(Int, String)] = {
    val movieTitles = movies.listItems.map(_.title)
    sortedValuesWithLabels(movieTitles)
  }

  def movieRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(movies.listItems.flatMap(_.rating))

  def movieRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(movies.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def movieYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(movies.listItems)

  def mostSeenOperaComposers: Seq[(Int, String)] = {
    val composers = operas.listItems.flatMap(_.composers)
    sortedValuesWithLabels(personsFromRawList(composers))
  }

  def mostVisitedOperaHouses: Seq[(Int, String)] = {
    val venues = operas.listItems.map(_.location).filterNot(_.isEmpty)
    sortedValuesWithLabels(venues)
  }

  def operaRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(operas.listItems.flatMap(_.rating))

  def operaRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(operas.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def operaYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(operas.listItems)

  def mostSeenPlayAuthors: Seq[(Int, String)] = {
    val authors = plays.listItems.flatMap(_.authors)
    sortedValuesWithLabels(personsFromRawList(authors))
  }

  def mostSeenPlayDirectors: Seq[(Int, String)] = {
    val directors = plays.listItems.flatMap(_.directors)
    sortedValuesWithLabels(personsFromRawList(directors))
  }

  def mostSeenPlayActors: Seq[(Int, String)] = {
    val actors = plays.listItems.flatMap(_.actors)
    sortedValuesWithLabels(personsFromRawList(actors))
  }

  def mostVisitedPlayTheatre: Seq[(Int, String)] = {
    val theatres = plays.listItems.map(_.location)
    sortedValuesWithLabels(theatres)
  }

  def playRatingsDistribution: Seq[(String, Int)] =
    ratingsDistribution(plays.listItems.flatMap(_.rating))

  def playRatingsEvolution: Seq[(String, MinAvgMax)] =
    ratingsEvolution(plays.listItems.flatMap(i => i.rating.map(r => (i.date, r))))

  def playYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(plays.listItems)

  def mostListenedToPodcasts: Seq[(Int, String)] = {
    val podcastNames = podcasts.listItems.map(_.name)
    sortedValuesWithLabels(podcastNames)
  }

  def podcastYearlyCounts: Seq[(String, Int)] =
    yearlyCounts(podcasts.listItems)

  private def sortedValuesWithLabels(strings: Seq[String]): Seq[(Int, String)] =
    strings
      .groupBy(string => string)
      .toSeq
      .map(kv => kv._2.size -> kv._1)
      .
      // Sort by count (highest first) and then by name (alphabetical order)
      sortBy(kv => (-kv._1, kv._2))

  private def personsFromRawList(rawList: Seq[String]): Seq[String] =
    rawList.flatMap(_.split("[,&]")).map(_.trim).filterNot(PersonsToIgnore.contains)

  private val PersonsToIgnore = Set("", "?", "etc.")

  private def ratingsDistribution(ratings: Seq[Double]): Seq[(String, Int)] = {

    for {
      rating <- BigDecimal(0.0) to BigDecimal(5.0) by BigDecimal(0.25)
      count = ratings.count(_ == rating)
    } yield f"$rating%1.2f" -> count
  }

  private def ratingsEvolution(datesAndRatings: Seq[(Partial, Double)]): Seq[(String, MinAvgMax)] =
    for {
      (yearOption, datesAndRatings) <- datesAndRatings
        .groupBy(dar => Try(dar._1.get(DateTimeFieldType.year())).toOption)
        .toSeq
        .sortBy(_._1)
      year <- yearOption
      minAvgMax = MinAvgMax(datesAndRatings.map(_._2))
    } yield (year.toString, minAvgMax)

  protected def yearlyCounts(listItems: Seq[ListItem]): Seq[(String, Int)] = {
    val itemCountsByYear = listItems.groupBy(li => li.date.year).flatMap { case (yearOpt, items) =>
      yearOpt.map(year => year -> items.size)
    }

    val minYear = itemCountsByYear.keys.min
    val maxYear = itemCountsByYear.keys.max

    (minYear to maxYear).map { year =>
      year.toString -> itemCountsByYear.getOrElse(year, 0)
    }
  }
}
