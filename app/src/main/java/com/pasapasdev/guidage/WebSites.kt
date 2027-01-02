package com.pasapasdev.guidage

/**
 * Les sujets où un faux site coûte cher, et les sites officiels que Guidâge connaît pour eux. Chaque adresse vient de sa source officielle
 * (docs/SITES.md). Sur ces sujets, le code répond seul : cette liste, ou les mots de la personne, mais jamais un site donné par l'IA.
 * Logique pure (WebSitesTest).
 */
internal object WebSites {

    /** Ils ont un numéro que personne n'imite : une mairie, un restaurant, une école… */
    private const val LOCAL = "mairies?|hotels?|restaurants?|restos?|pizz\\w+|creperies?|brasseries?|cafes?|bars?|boulang\\w+|boucher\\w*|patisser\\w+|traiteurs?|fleuristes?|coiff\\w+|ecoles?|colleges?|lycees?|creches?|cinemas?|theatres?|musees?|" +
        "bibliotheques?|mediatheques?|piscines?|eglises?|paroisses?|gares?|aeroports?|campings?|gites?|taxis?|garag\\w+|veterinaires?|magasins?|boutiques?|librairies?|opticiens?|clubs?|associations?|office d[eu]|decheter\\w+|cordonniers?|pressings?|salles?|stades?|" +
        "town|city|bakery|bakeries|butchers?|florists?|hair\\w*|barbers?|salons?|schools?|nurser\\w+|theaters?|museums?|librar\\w+|pools?|church\\w*|stations?|airports?|campsites?|cabs?|mechanics?|vets?|shops?|stores?|gyms?|opticians?"
    /** « Numéro de série », « numéros du loto » : ce ne sont pas ceux d'un téléphone. « Joindre un fichier », « appeler un ami » : rien à chercher non plus. */
    private const val NOT_A_LINE = "$LOCAL|series?|suivi|commandes?|colis|siret|siren|tva|comptes?|cartes?|contrats?|clients?|dossiers?|pages?|rues?|chambres?|vols?|trains?|departements?|imei|modeles?|versions?|loto|jours?|chance|urgences?|immatriculation|telephones?|tel|" +
        "portables?|mobiles?|fixes?|dominos?|places?|lots?|factures?|licence|gagnants?|complementaires?|inconnus?|masques?|prives?|surtaxes?|verts?|utiles?|virtuels?|etrangers?|un|deux|trois|\\d+|" +
        "quelqu|amis?|amies?|famille|fils|fille|enfants?|petits?|mari|femme|voisins?|voisines?|gens|personnes?|fichiers?|photos?|pieces?|documents?|pdf|images?|videos?|l etranger|numeros?|par|sur|avec|depuis|sans|en|gratuitement|" +
        "lens(?:es)?|of|someone|friends?|family|son|daughter|people|from|recorders?|blockers?|forwarding|waiting|centers?|centres?|numbers?|for"

    /** Les sujets réservés, du plus précis au plus large : le premier reconnu l'emporte. [asks] : dans une phrase sans accents ni ponctuation. */
    enum class Topic(asks: String) {
        SCAM(
            "(?:anti ?)?virus(?! (?:de|du|grippe|saisonnier|hiver))|arnaques?|escro\\w*|pirat(?:age|ages|er)|(?:compte|telephone|portable|ordinateur|mail|facebook|whatsapp|instagram) pirates?|phishing|hameconnage|" +
                "faux (?:support|technicien|conseiller|banquier|sites?)|cybermalveillance|17 ?cyber|depannage (?:informatique|ordinateur|pc|tablette|telephone)|support technique|assistance (?:technique|informatique|a distance)|" +
                "(?:prise|prendre) (?:de |la )*main a distance|scams?|scammers?|fraud\\w*|hack(?:ed|ers?|ing)|malware|tech support|remote (?:access|assistance|support|control)|(?:computer|laptop|pc) repairs?|identity theft"
        ),
        /** Une page peut donner une copie piégée d'une appli connue. */
        APP("(?:telecharge\\w*|installe\\w*|obtenir|avoir|download\\w*|install\\w*|get) (?:\\w+ ){0,4}(?:applis?|applications?|apps?|logiciels?|software)|(?:fichiers? )?apks?"),
        CARE(
            "maisons? de retraite|ehpad|apa|residences? (?:autonomie|seniors?)|aides? (?:a domicile|menageres?)|(?:perte d )?autonomie|aidants?|teleassistances?|portage (?:de |des )*repas|personnes? agees?|" +
                "care homes?|nursing homes?|home care|assisted living|meals on wheels|attendance allowance"
        ),
        FINE("amendes?|contraventions?|payer (?:un |mon |le )?pv|proces verbal|antai|forfait (?:de )?post stationnement|(?:parking|speeding|traffic) (?:fines?|tickets?)|penalty charges?|pay (?:a |my |the )?fines?"),
        TAX(
            "impots?|fisc|revenus|taxes? (?:fonciere|d habitation|locale|d amenagement)s?|avis d impo\\w+|prelevement a la source|finances publiques|tresor public|(?:income |council |property |road |car )?tax(?:es)?|irs|hmrc"
        ),
        PAPERS(
            "cartes? grises?|certificat d immatriculation|immatricul\\w+|permis(?! de construire)|cartes? (?:nationale )?d identite|cni|passeports?|titres? (?:de sejour|securises?)|ants|france titres|" +
                "driv(?:ing|er s|ers?) licen[cs]es?|passports?|id cards?|(?:vehicle|car) registration|dvla"
        ),
        HEALTH(
            "ameli|assurance maladie|securite sociale|secu|cartes? vitales?|cpam|mutuelles?|medecins?|docteurs?|generalistes?|dentistes?|dentaires?|kine\\w*|infirmi\\w+|ophtalmo\\w*|cardiolog\\w*|dermato\\w*|gynecolog\\w*|" +
                "psycholog\\w*|psychiatr\\w*|pharmacies?|hopita\\w+|cliniques?|urgences|medicaments?|medical\\w*|vaccin\\w*|symptomes?|maladies?|cancers?|diabet\\w*|tension arterielle|arthrose|cholesterol|grippe|covid|" +
                "douleurs?|mal (?:au|a la|aux) \\w+|traitements?|sante|prise de sang|mammographie|health\\w*|doctors?|gp|dentists?|hospitals?|pharmac(?:y|ies|ists?)|medicines?|medications?|symptoms?|diseases?|nhs|medicare|" +
                "(?:back|chest|knee|stomach|joint) pains?|blood (?:test|pressure|sugar)"
        ),
        ENERGY("cheques? energie|maprimerenov|ma prime renov|renovation energetique|isolation|pompes? a chaleur|panneaux? (?:solaires?|photovoltaiques?)|energy (?:checks?|bills?)|warm home discount|winter fuel(?: payment| allowance)?"),
        JOB("france travail|pole emploi|chomage|demandeurs? d emploi|unemployment(?: benefits?)?|jobseekers?"),
        PENSION(
            "retraites?|retraite complementaire|reversion|releve de carriere|trimestres|agirc|arrco|cnav|carsat|msa|(?<!demi )pensions?(?! (?:pour|de famille|complete|canine|feline))|social security|retirement|old age security"
        ),
        BENEFITS(
            "caf|allocations?(?: familiales?)?|apl|aides? (?:au logement|sociales?|financieres?|de l etat)|rsa|primes? (?:d activite|de noel|de rentree)|droits sociaux|minimum vieillesse|aspa|aah|mdph|" +
                "universal credit|housing benefit|food stamps|snap|medicaid|(?:government |state |disability |social )?benefits?(?! of)|centrelink"
        ),
        /** Trois démarches d'automobiliste ou de salarié, souvent imitées par SMS. */
        STICKER("(?:(?:vignettes?|pastilles?|certificats?|macarons?) )?crit ?air|(?:vignettes?|pastilles?) (?:anti ?)?pollution|certificats? (?:de )?qualite de l air"),
        TOLL("flux libre|peages? sans barrieres?|(?:payer|regler) (?:un |mon |mes |le |les |des )?(?:trajets? d )?(?:peages?|autoroutes?)|free flow tolls?|(?:pay|unpaid) (?:a |my |the |an )?(?:highway |bridge |road )?tolls?|toll (?:bill|charge|payment)s?"),
        TRAINING("compte (?:personnel )?(?:de )?formation|cpf"),
        LEGAL("notaires?|successions?|heritages?|heritiers?|testaments?|donations?|avocats?|divorces?|tutelle|curatelle|probate|inheritance|last will|(?:make|write|writing|making) (?:a |my )?will|solicitors?|notary"),
        INVEST(
            "crypto\\w*|bitcoins?|ethereum|placements?|investi\\w*|trading|forex|bourse(?! (?:aux?|scolaire|d etudes?))|epargne|livret a|assurance vie|lingots?|invest(?:ing|ments?|ors?)?|stock market|shares|savings?|gold (?:bars?|coins?)"
        ),
        STATE(
            "service public|demarches?|administrati\\w+|prefectures?|(?:acte|extrait|copie)s? (?:integrale )?(?:d acte )?(?:de |d )?(?:naissance|mariage|deces)|livret de famille|listes? electorales?|cartes? electorales?|procurations?|" +
                "casier judiciaire|france ?connect|france identite|visas?(?= pour| touristique| de)|esta|permis de construire|timbres? fisca(?:l|ux)|(?:birth|marriage|death) certificates?|(?:register|registration) to vote|voter registration|" +
                "government(?: services?)?|gouvernement"
        ),
        /** « Le numéro du service client de… » : les faux numéros passent souvent devant les vrais. */
        HELPLINE(
            "services? clients?|service apres vente|sav|(?:numero|telephone|contact|contacter|joindre|appeler) (?:\\w+ ){0,5}(?:assistance|hotline|conseiller)|customer (?:service|services|support|care)|help ?lines?|hotlines?|" +
                "(?:phone )?number (?:for|of) \\w+(?: \\w+){0,2} support"
        ),
        BANK(
            "banques?(?! (?:d images?|alimentaires?))|bancaires?|comptes? (?:courants?|joints?|en banque)|cartes? (?:bleues?|visa|mastercard|de credit)|virements?|rib|iban|credits? (?:immobilier|conso\\w*|renouvelable|auto|a la consommation)|" +
                "prets? (?:immobiliers?|personnels?|auto|a la consommation|d argent)|rachats? de credits?|paypal|western union|credit (?:agricole|mutuel|lyonnais|du nord|cooperatif)|societe generale|bnp(?: paribas)?|lcl|bourso\\w+|fortuneo|" +
                "hello bank|revolut|n26|banks?(?! holidays?)|banking|loans?|mortgages?|(?:credit|debit) cards?"
        ),
        POST("la poste|bureaux? de poste|colissimo|lettres? (?:recommandee|suivie)s?|royal mail|usps|post ?offices?|postal service"),
        PARCEL(
            "colis|livraisons?(?! (?:de |d |a )*(?:pizzas?|repas|courses|fleurs|sushis?|plats?|domicile))|chronopost|mondial relay|relais colis|dpd|ups|fedex|dhl|gls|suivi (?:de |d |du |ma |une )*(?:commande|lettre|courrier|envoi)|" +
                "parcels?|packages?(?! (?:holidays?|tours?|deals?))|track(?:ing)? (?:my |a |the )*(?:order|item|parcel|package|letter)s?|(?:parcel|missed) delivery"
        ),
        REPAIR("depann\\w+|serruriers?|plombiers?|plomberie|chauffagistes?|electriciens?|vitriers?|couvreurs?|debouch\\w+|ramon(?:eurs?|age)|locksmiths?|plumbers?|electricians?|roofers?|handyman"),
        /** « Le numéro d'Orange », « joindre Amazon » : la même chose que [HELPLINE], sans le mot « client ». En dernier : la Poste ou un plombier ont déjà leur sujet. */
        CONTACT(
            "(?:numeros?|coordonnees|(?<!de )contacts?|assistance)(?: (?:de )?(?:telephone|tel|contact|portable|assistance|reclamation))?(?: (?:gratuit|direct|vert|non surtaxe))?(?: (?:de|d|du|des|pour|chez|a)(?: (?:la|le|l|les|mon|ma|mes|notre|un|une))?) (?!(?:$NOT_A_LINE|contact|assistance|reclamation|la|le|l|les|mon|ma|mes|notre|un|une)(?: |$))\\w+|" +
                "(?:numeros?|(?<!de )contact)(?: (?:de )?(?:telephone|tel))? (?!(?:$NOT_A_LINE|de|d|du|des|pour|chez|a|la|le|l|les|mon|ma|mes|notre|et|ou|est|qui)(?: |$))\\w+|" +
                "(?<!s )(?:joindre|contacter|appeler|rappeler|telephoner a|parler a)(?: (?:la|le|l|les|mon|ma|mes|notre|un|une|des))? (?!(?:$NOT_A_LINE|la|le|l|les|mon|ma|mes|notre|un|une|des)(?: |$))\\w+|" +
                "(?:(?:phone|telephone|contact|support|toll free|helpline|freephone) )?numbers? (?:for|to|at)(?: (?:the|my|a|an))? (?!(?:$NOT_A_LINE|the|my|a|an)(?: |$))\\w+|(?:phone|telephone|contact|support|toll free|helpline|freephone) numbers? of(?: (?:the|my|a|an))? (?!(?:$NOT_A_LINE|the|my|a|an)(?: |$))\\w+|" +
                "(?!(?:$NOT_A_LINE|the|my|a|an)(?: |$))\\w+(?: (?!(?:$NOT_A_LINE)(?: |$))\\w+){0,3} (?:phone|telephone|contact|support|toll free|helpline) numbers?|" +
                "(?:(?<!de )contact|reach|call|get hold of|get in touch with|get through to|(?:speak|talk) (?:to|with)(?: (?:someone|a human|a person|somebody) (?:at|from))?)(?: (?:the|my|a|an))? (?!(?:$NOT_A_LINE|the|my|a|an|me|us)(?: |$))\\w+"
        );

        val asks = Regex("(?:^| )(?:$asks)(?= |$)")

        /** Ce qu'il vaut mieux faire, dit avant de chercher quand la liste n'a pas de site pour ce sujet. */
        val care: String get() = when (this) {
            SCAM -> tr("Un message qui annonce un virus et donne un numéro à appeler est une arnaque. N'appelle pas, et ne laisse personne prendre la main sur ton téléphone.")
            APP -> tr("Une application s'installe depuis le magasin d'applications de ton téléphone. Une page internet peut en donner une copie piégée.")
            BANK -> tr("Pour ta banque, passe plutôt par son application, ou par l'adresse écrite sur tes relevés. Les faux sites de banque sont nombreux.")
            HELPLINE, CONTACT -> tr("De faux numéros de service client circulent sur internet. Le bon est écrit sur ta facture, ou dans l'application de l'entreprise.")
            POST, PARCEL -> tr("Pour un colis, pars plutôt du site ou de l'application où tu as commandé : le suivi y est. Un message qui réclame quelques euros pour livrer est une arnaque.")
            REPAIR -> tr("Pour un dépannage chez toi, demande d'abord à un proche ou à ton assurance habitation. Fais-toi toujours dire le prix avant.")
            INVEST -> tr("Un gain rapide et sans risque n'existe pas. Avant de placer de l'argent, parles-en à ta banque ou à un proche.")
            else -> tr("Sur ce sujet, des sites imitent ceux de l'administration, et certains font payer ce qui est gratuit. Regarde bien l'adresse avant d'écrire quoi que ce soit.")
        }
    }

    /** [address] : à écrire dans la barre, telle que son organisme la publie. [names] : ceux qui suffisent à demander ce site. */
    class Site(val country: String, val address: String, val topics: Set<Topic>, names: String) {
        val host = address.removePrefix("www.")
        private val named = Regex(names.replace("(", "(?:"))
        fun named(subject: String) = named.matches(subject)
    }

    /** Pays, adresse, sujets, noms. Pour un sujet, le premier site est celui qui le traite le mieux. */
    private const val LIST = """
FR | www.impots.gouv.fr | TAX | impots?( gouv)?( fr)?|service des impots|centre des impots|finances publiques
FR | ants.gouv.fr | PAPERS | ants|france titres|titres securises
FR | www.ameli.fr | HEALTH | (mon )?(compte )?ameli|assurance maladie|securite sociale|secu|cpam
FR | www.caf.fr | BENEFITS | caf|caisse d allocations familiales|allocations familiales
FR | www.info-retraite.fr | PENSION | info retraite|(mon )?compte retraite
FR | www.lassuranceretraite.fr | PENSION | (l )?assurance retraite|cnav|carsat
FR | www.agirc-arrco.fr | PENSION | agirc( arrco)?|arrco|retraite complementaire
FR | www.msa.fr | PENSION HEALTH | msa|mutualite sociale agricole
FR | www.service-public.gouv.fr | STATE PAPERS LEGAL FINE BENEFITS TAX HEALTH PENSION CARE JOB | service public( fr)?|administration( francaise)?
FR | www.francetravail.fr | JOB | france travail|pole emploi
FR | www.certificat-air.gouv.fr | STICKER | (vignettes? |certificats? |pastilles? )?crit ?air|certificat air
FR | peage-flux-libre.gouv.fr | TOLL | (peages? )?((en|a) )?flux libre
FR | www.moncompteformation.gouv.fr | TRAINING | (mon )?compte (personnel )?(de )?formation|(mon )?cpf
FR | www.mesdroitssociaux.gouv.fr | BENEFITS | (mes |portail des )?droits sociaux
FR | www.pour-les-personnes-agees.gouv.fr | CARE | (pour les )?personnes agees
FR | www.amendes.gouv.fr | FINE | (payer |regler )?(une |mon |mes |les |l |son )?(amendes?|contraventions?|pv)( gouv)?( fr)?
FR | www.antai.gouv.fr | FINE | antai
FR | chequeenergie.gouv.fr | ENERGY | cheques? energie
FR | france-renov.gouv.fr | ENERGY | france renov|maprimerenov|ma prime renov
FR | www.cybermalveillance.gouv.fr | SCAM | cybermalveillance|17 ?cyber
FR | www.sante.fr | HEALTH | sante( fr)?
FR | annuairesante.ameli.fr | HEALTH | annuaire sante
FR | www.notaires.fr | LEGAL | notaires?( de france)?|chambre des notaires
FR | www.abe-infoservice.fr | INVEST | abe info ?service
FR | www.amf-france.org | INVEST | amf|autorite des marches financiers
FR | www.laposte.fr | POST | la poste|poste|colissimo
GB | www.gov.uk | STATE TAX PAPERS BENEFITS PENSION FINE JOB ENERGY CARE LEGAL SCAM | gov uk|(uk )?government|hmrc|dvla
GB | www.nhs.uk | HEALTH CARE | nhs
GB | www.fca.org.uk | INVEST SCAM | fca|financial conduct authority
GB | www.royalmail.com | POST | royal mail
US | www.usa.gov | STATE PAPERS BENEFITS JOB ENERGY CARE | usa gov|(us |u s )?government
US | www.irs.gov | TAX | irs|internal revenue service
US | www.ssa.gov | PENSION BENEFITS | social security( administration| office)?|ssa
US | www.medicare.gov | HEALTH | medicare
US | travel.state.gov | PAPERS | (us )?passports?|state department
US | consumer.ftc.gov | SCAM INVEST | ftc|federal trade commission
US | www.usps.com | POST | usps|post office|(us |u s )?postal service
CA | www.canada.ca | STATE TAX PAPERS BENEFITS PENSION HEALTH JOB SCAM | (gouvernement du |government of )?canada( ca)?|service canada
IE | www.citizensinformation.ie | STATE TAX PAPERS BENEFITS PENSION CARE JOB LEGAL HEALTH | citizens information
IE | www.gov.ie | STATE | gov ie|(irish )?government
AU | my.gov.au | STATE TAX BENEFITS HEALTH | my ?gov
AU | www.servicesaustralia.gov.au | BENEFITS PENSION HEALTH CARE SCAM | services australia|centrelink|medicare
NZ | www.govt.nz | STATE TAX PAPERS BENEFITS PENSION HEALTH CARE JOB | govt nz|(new zealand )?government
BE | www.belgium.be | STATE TAX PAPERS BENEFITS PENSION HEALTH JOB | belgium be|(gouvernement|government)
CH | www.ch.ch | STATE TAX PAPERS BENEFITS PENSION HEALTH JOB | ch ch|confederation
LU | guichet.public.lu | STATE TAX PAPERS BENEFITS PENSION HEALTH JOB | guichet( public)?( lu)?
"""

    val all: List<Site> by lazy {
        LIST.trim().lines().map { line ->
            val (country, address, topics) = line.split(" | ")
            Site(country, address, topics.split(' ').map { Topic.valueOf(it) }.toSet(), line.split(" | ", limit = 4)[3])
        }
    }

    /** L'outre-mer a les mêmes sites que la métropole. */
    private fun of(country: String) = (if (country in UnknownNumber.FRANCE) "FR" else country).let { c -> all.filter { it.country == c } }

    /** Ces mots ne cherchent pas une démarche : une recette pour diabétique, un film de pirates. */
    private val ELSE = Regex("(?:^| )(?:recettes?|films?|series?|livres?|romans?|chansons?|paroles|jeux|jeu|deguisements?|poemes?|dessins?|coloriages?|recipes?|movies?|books?|novels?|songs?|lyrics|games?|poems?)(?= |$)")

    /** Le sujet réservé dont parle cette phrase ([Folded.text]), ou null. */
    fun topic(text: String): Topic? = if (ELSE.containsMatchIn(text)) null else Topic.entries.firstOrNull { it.asks.containsMatchIn(text) }

    /** Le site demandé par son nom : « ameli », « la caf ». */
    fun named(subject: String, country: String): Site? = subject.replace(ARTICLE, "").let { s -> of(country).firstOrNull { it.named(s) } }
    private val ARTICLE = Regex("^(?:le |la |les |l |the )")
    /** Un des sites de la liste porte ce nom, dans un pays ou un autre. */
    fun known(subject: String): Boolean = all.any { it.named(subject.replace(ARTICLE, "")) }

    /** Les sites officiels de ce sujet, le plus utile d'abord. */
    fun official(t: Topic, country: String): List<Site> = of(country).filter { t in it.topics }.sortedBy { it.topics.size }

    /** L'ancienne adresse d'un site officiel mène toujours à la nouvelle, et des pages de l'État la citent encore. */
    private val FORMER = mapOf("service-public.fr" to "service-public.gouv.fr")
    fun current(host: String): String = FORMER.entries.firstOrNull { (old, _) -> host == old || host.endsWith(".$old") }?.let { (old, new) -> host.removeSuffix(old) + new } ?: host

    /** Cette adresse est dans la liste, ou finit comme seules les administrations en ont le droit. */
    fun verified(host: String): Boolean = current(host).let { h -> all.any { it.host == h } || STATE_ONLY.any { h.endsWith(it) } }
    private val STATE_ONLY = listOf(".gouv.fr", ".gov", ".gov.uk", ".nhs.uk", ".gc.ca", ".gov.au", ".govt.nz", ".gov.ie")

    /** « impots-gouv.info » : elle a l'air officielle, et ne l'est pas. */
    fun lookalike(host: String): Boolean = !verified(host) && (LONG.any { it in host.replace("-", "").replace(".", "") } || host.split('.', '-').any { it in SHORT })
    private val LONG = listOf(
        "impot", "gouv", "ameli", "assurancemaladie", "cartegrise", "cartevitale", "cartebancaire", "banque", "securite", "paypal", "antai", "amende", "colissimo", "laposte", "chronopost", "francetravail", "servicepublic",
        "passeport", "passport", "permis", "chequeenergie", "cheque-energie", "franceconnect", "maprimerenov", "creditagricole", "creditmutuel", "royalmail", "medicare", "socialsecurity", "parcel", "customs", "douane", "microsoft"
    )
    private val SHORT = setOf("caf", "ants", "rsa", "apl", "cpam", "cpf", "gov", "irs", "ssa", "nhs", "dvla", "hmrc", "usps", "bank", "sante", "retraite", "colis", "support", "login", "secure", "verification")
}
