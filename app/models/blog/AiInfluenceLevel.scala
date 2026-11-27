package models.blog

/** How much an AI had to do with a post, on Daniel Miessler's AI Influence Level scale (0 to 6). */
object AiInfluenceLevel {
  val Url = "https://danielmiessler.com/blog/ai-influence-level-ail"

  val Default = 0

  // The official names, each with a short explanation
  private val English = Seq(
    "Human created, no AI involved",
    "Human created, minor AI assistance (spelling, grammar)",
    "Human created, major AI augmentation (the AI added content)",
    "AI created, human full structure (outline entirely set by the human)",
    "AI created, human basic idea (the human only brought the idea)",
    "AI created, human request (the idea came from the AI)",
    "AI initiated, no human involvement (nobody asked for it)"
  )

  private val French = Seq(
    "Créé par un humain, sans aucune IA",
    "Créé par un humain, assistance mineure d'une IA (orthographe, grammaire)",
    "Créé par un humain, augmentation majeure par une IA (l'IA a ajouté du contenu)",
    "Créé par une IA, structure complète d'un humain (plan entièrement fixé par l'humain)",
    "Créé par une IA, idée de base d'un humain (l'humain n'a apporté que l'idée)",
    "Créé par une IA, à la demande d'un humain (l'idée vient de l'IA)",
    "Initié par une IA, sans intervention humaine (personne ne l'a demandé)"
  )

  def isValid(level: Int): Boolean = English.indices.contains(level)

  def name(french: Boolean): String =
    if (french) "Niveau d'influence de l'IA" else "AI Influence Level"

  def description(level: Int, french: Boolean): String = (if (french) French else English) (level)
}
