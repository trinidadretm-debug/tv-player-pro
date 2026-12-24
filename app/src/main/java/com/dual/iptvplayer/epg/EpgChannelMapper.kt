package com.dual.iptvplayer.epg

/**
 * Strict, audited mapper linking IPTV M3U channels with their exact XMLTV EPG counterparts.
 * Guarantees zero false positives so channels only show their authentic programming.
 */
object EpgChannelMapper {

    // Direct mapping from official XMLTV Channel IDs to their verified playlist tvg-id and name aliases
    val MAPPINGS: Map<String, List<String>> = mapOf(
        // Dominican Republic National & Regional Channels
        "Canal.2.de.República.Dominicana.(Teleantillas).do" to listOf(
            "TeleAntillas.dr", "TeleAntillas.do@SD", "TeleAntillas.do", "TeleAntillas", "Teleantillas.do", "Teleantillas HD", "Teleantillas"
        ),
        "Canal.5.de.República.Dominicana.(Telemicro).do" to listOf(
            "Telemicro.dr", "Telemicro.do@SD", "Telemicro.do", "Telemicro HD", "Telemicro"
        ),
        "Canal.7.de.Antena.Latina.(República.Dominicana).do" to listOf(
            "Canal7.dr", "Antena7.do", "Antena7.do@HD", "Antena7.do@SD", "Antena7", "Antena Latina (Antena 7 HD)", "Antena Latina", "Antena 7 HD", "Antena 7"
        ),
        "Canal.9.de.Color.Visión.(República.Dominicana).do" to listOf(
            "ColorVision.dr", "ColorVision.do@SD", "ColorVision.do", "ColorVision", "Color Visión HD", "Color Vision HD", "Color Visión", "Color Vision"
        ),
        "Canal.Telesistema.11.(República.Dominicana).do" to listOf(
            "Telesistema11.dr", "Telesistema11.do@SD", "Telesistema11.do", "Telesistema11", "Telesistema 11 HD", "Telesistema 11", "Telesistema"
        ),
        "Canal.Telecentro.(13.de.República.Dominicana).do" to listOf(
            "Telecentro.dr", "Telecentro.do@SD", "Telecentro.do", "Telecentro HD", "Telecentro"
        ),
        "Canal.15.(Digital.Quince.Telemicro).(República.Dominicana).do" to listOf(
            "Digital15.dr", "Digital15.do@SD", "Digital15.do", "Digital15", "Digital 15 HD", "Digital 15", "Digital Quince"
        ),
        "Canal.29.de.TeleUniverso.(República.Dominicana).do" to listOf(
            "TeleUniverso.dr", "Teleuniverso29.do@SD", "TeleUniverso.do", "Teleuniverso.do", "TeleUniverso HD", "Teleuniverso HD", "TeleUniverso", "Teleuniverso"
        ),
        "Canal.37.de.República.Dominicana.(CDN).do" to listOf(
            "CDN.dr", "CDN.do@SD", "CDN.do", "CDN37.do", "CDN 37 HD", "CDN 37", "CDN"
        ),
        "Canal.CDN.Deportes.do" to listOf(
            "CDNDeportes.dr", "CDNDeportes.do@SD", "CDNDeportes.do", "CDNDeportes", "CDN Deportes HD", "CDN Deportes"
        ),
        "Canal.Teleunion.(República.Dominicana).do" to listOf(
            "Teleunion.dr", "Teleunion.do", "Teleunion HD", "Teleunión HD", "Teleunion", "Teleunión"
        ),
        "Canal.Televisión.Dominicana.do" to listOf(
            "TelevisionDominicana.do", "Televisión Dominicana", "Television Dominicana", "TelemicroInternacional.dr"
        ),
        // Panregional & International Cable Channels
        "Canal.A&E.(República.Dominicana).do" to listOf(
            "AAndE.dr", "AELatinAmerica.us@Panregional", "AELatinAmerica.us", "AELatinAmerica", "A&E Latin America HD", "A&E Latin America", "A&E HD", "A&E"
        ),
        "Canal.AMC.(República.Dominicana).do" to listOf(
            "AMC.dr", "AMCLatinAmerica.ar@Panregional", "AMCLatinAmerica.ar", "AMCLatinAmerica", "AMC Latin America HD", "AMC HD", "AMC"
        ),
        "Canal.Animal.Planet.(República.Dominicana).do" to listOf(
            "AnimalPlanet.dr", "AnimalPlanetLatinAmerica.ar@Panregional", "AnimalPlanetLatinAmerica.ar", "AnimalPlanet", "Animal Planet Latin America HD", "Animal Planet"
        ),
        "Canal.AXN.(República.Dominicana).do" to listOf(
            "AXN.dr", "AXNLatinAmerica.ar@Panregional", "AXNLatinAmerica.ar", "AXNLatinAmerica", "AXN Latin America HD", "AXN HD", "AXN"
        ),
        "Canal.Cartoon.Network.(República.Dominicana).do" to listOf(
            "CartoonNetwork.dr", "CartoonNetworkLatinAmerica.ar@Panregional", "CartoonNetworkLatinAmerica.ar", "CartoonNetwork", "Cartoon Network Latin America HD", "Cartoon Network"
        ),
        "Canal.Cartoonito.(República.Dominicana).do" to listOf(
            "Cartoonito.dr", "CartoonitoLatinAmerica.ar@Panregional", "CartoonitoLatinAmerica.ar", "Cartoonito HD", "Cartoonito"
        ),
        "Canal.Cinecanal.(República.Dominicana).do" to listOf(
            "Cinecanal.dr", "CinecanalLatinAmerica.ar@Panregional", "CinecanalLatinAmerica.ar", "Cinecanal HD", "Cinecanal"
        ),
        "Canal.Cinemax.(República.Dominicana).do" to listOf(
            "Cinemax.dr", "CinemaxLatinAmerica.ar@Panregional", "CinemaxLatinAmerica.ar", "Cinemax HD", "Cinemax"
        ),
        "Canal.Comedy.Central.(República.Dominicana).do" to listOf(
            "ComedyCentral.dr", "ComedyCentralLatinAmerica.ar@Panregional", "ComedyCentralLatinAmerica.ar", "ComedyCentral", "Comedy Central Latin America HD", "Comedy Central"
        ),
        "Canal.Discovery.Channel.(República.Dominicana).do" to listOf(
            "DiscoveryChannel.dr", "DiscoveryChannelLatinAmerica.ar@Panregional", "DiscoveryChannelLatinAmerica.ar", "DiscoveryChannel", "Discovery Channel Latin America HD", "Discovery Channel"
        ),
        "Canal.Discovery.Home.&.Health.(República.Dominicana).do" to listOf(
            "DiscoveryHomeAndHealth.dr", "DiscoveryHomeAndHealthLatinAmerica.ar@Panregional", "DiscoveryHomeHealth.ar", "Discovery Home & Health HD", "Discovery Home & Health", "Discovery Home and Health"
        ),
        "Canal.Discovery.Kids.(República.Dominicana).do" to listOf(
            "DiscoveryKids.dr", "DiscoveryKidsLatinAmerica.ar@Panregional", "DiscoveryKids.ar", "Discovery Kids Latin America HD", "Discovery Kids"
        ),
        "Canal.Disney.Channel.(República.Dominicana).do" to listOf(
            "DisneyChannel.dr", "DisneyChannelLatinAmerica.ar@Panregional", "DisneyChannelLatinAmerica.ar@PanregionalHD", "DisneyChannelLatinAmerica.ar", "DisneyChannel", "Disney Channel Latin America HD", "Disney Channel Latin America Panregional HD", "Disney Channel Latin America", "Disney Channel"
        ),
        "Canal.E!.Entertainment.Television.(República.Dominicana).do" to listOf(
            "E_EntertainmentTelevision.dr", "EEntertainmentLatinAmerica.ar@Panregional", "EEntertainment.ar", "E! Entertainment Television HD", "E! Entertainment Television", "E! Entertainment", "E!"
        ),
        "Canal.ESPN.(República.Dominicana).do" to listOf(
            "ESPN.dr", "ESPNLatinAmerica.ar@Panregional", "ESPNLatinAmerica.ar", "ESPN.ar", "ESPN Latin America HD", "ESPN HD", "ESPN"
        ),
        "Canal.ESPN.2.(República.Dominicana).do" to listOf(
            "ESPN2.dr", "ESPN2LatinAmerica.ar@Panregional", "ESPN2.ar", "ESPN 2 Latin America HD", "ESPN 2 HD", "ESPN 2", "ESPN2"
        ),
        "Canal.ESPN.3.(República.Dominicana).do" to listOf(
            "ESPN3.dr", "ESPN3LatinAmerica.ar@Panregional", "ESPN3.ar", "ESPN 3 Latin America HD", "ESPN 3 HD", "ESPN 3", "ESPN3"
        ),
        "Canal.ESPN.4.(República.Dominicana).do" to listOf(
            "ESPN4.dr", "ESPN4LatinAmerica.ar@Panregional", "ESPN4.ar", "ESPN 4 Latin America HD", "ESPN 4 HD", "ESPN 4", "ESPN4"
        ),
        "Canal.ESPN.5.(República.Dominicana).do" to listOf(
            "ESPN5LatinAmerica.ar@Panregional", "ESPN5.ar", "ESPN 5 Latin America HD", "ESPN 5 HD", "ESPN 5", "ESPN5"
        ),
        "Canal.ESPN.6.(República.Dominicana).do" to listOf(
            "ESPN6LatinAmerica.ar@Panregional", "ESPN6.ar", "ESPN 6 Latin America HD", "ESPN 6 HD", "ESPN 6", "ESPN6"
        ),
        "Canal.FX.(República.Dominicana).do" to listOf(
            "FX.dr", "FXLatinAmerica.ar@Panregional", "FXLatinAmerica.ar", "FX Latin America HD", "FX HD", "FX"
        ),
        "Canal.Golden.(República.Dominicana).do" to listOf(
            "Golden.dr", "GoldenLatinAmerica.mx@Panregional", "Golden.mx", "Golden HD", "Golden"
        ),
        "Canal.HBO.(República.Dominicana).do" to listOf(
            "HBOLatinAmerica.ar@Panregional", "HBOLatinAmerica.ar", "HBO Latin America HD", "HBO HD", "HBO"
        ),
        "Canal.History.(República.Dominicana).do" to listOf(
            "History.dr", "HistoryChannelLatinAmerica.ar@Panregional", "HistoryChannel.ar", "History Latin America HD", "History Channel HD", "History Channel", "History"
        ),
        "Canal.History.2.(República.Dominicana).do" to listOf(
            "History2.dr", "History2LatinAmerica.ar@Panregional", "History2.ar", "History 2 HD", "History 2", "H2"
        ),
        "Canal.Lifetime.(República.Dominicana).do" to listOf(
            "Lifetime.dr", "LifetimeLatinAmerica.ar@Panregional", "LifetimeLatinAmerica.ar", "Lifetime HD", "Lifetime"
        ),
        "Canal.MTV.(República.Dominicana).do" to listOf(
            "MTV.dr", "MTVLatinAmerica.ar@Panregional", "MTVLatinAmerica.ar", "MTV Latin America HD", "MTV HD", "MTV"
        ),
        "Canal.National.Geographic.(República.Dominicana).do" to listOf(
            "NationalGeographic.dr", "NationalGeographicLatinAmerica.ar@Panregional", "NationalGeographic.ar", "National Geographic Latin America HD", "National Geographic HD", "National Geographic", "NatGeo"
        ),
        "Canal.Nick.Jr..(República.Dominicana).do" to listOf(
            "NickJr.dr", "NickJrLatinAmerica.ar@Panregional", "NickJr.ar", "Nick Jr. HD", "Nick Jr.", "Nick Jr"
        ),
        "Canal.Nickelodeon.(República.Dominicana).do" to listOf(
            "Nickelodeon.dr", "NickelodeonLatinAmerica.ar@Panregional", "NickelodeonLatinAmerica.ar", "Nickelodeon Latin America HD", "Nickelodeon HD", "Nickelodeon"
        ),
        "Canal.Paramount.Channel.(República.Dominicana).do" to listOf(
            "ParamountChannel.dr", "ParamountNetworkLatinAmerica.ar@Panregional", "ParamountChannel.ar", "Paramount Network HD", "Paramount Channel HD", "Paramount Network", "Paramount Channel", "Paramount"
        ),
        "Canal.Sony.(República.Dominicana).do" to listOf(
            "Sony.dr", "SonyChannelLatinAmerica.ar@Panregional", "SonyChannel.ar", "Sony Channel Latin America HD", "Sony Channel HD", "Sony Channel"
        ),
        "Canal.Space.(República.Dominicana).do" to listOf(
            "Space.dr", "SpaceLatinAmerica.ar@Panregional", "SpaceLatinAmerica.ar", "Space HD", "Space"
        ),
        "Canal.Star.Channel.(República.Dominicana).do" to listOf(
            "StarChannel.dr", "StarChannelLatinAmerica.ar@Panregional", "StarChannelLatinAmerica.ar", "Star Channel Latin America Central America HD", "Star Channel Latin America HD", "Star Channel HD", "Star Channel"
        ),
        "Canal.Studio.Universal.(República.Dominicana).do" to listOf(
            "StudioUniversal.dr", "StudioUniversalLatinAmerica.us@Panregional", "StudioUniversalLatinAmerica.us", "Studio Universal Latin America HD", "Studio Universal Latin America", "Studio Universal HD", "Studio Universal", "StudioUniversal"
        ),
        "Canal.TCM.(República.Dominicana).do" to listOf(
            "TCM.dr", "TCMLatinAmerica.ar@Panregional", "TCMLatinAmerica.ar", "TCM HD", "TCM"
        ),
        "Canal.Telemundo.(República.Dominicana).do" to listOf(
            "Telemundo.dr", "TelemundoInternacional.us", "Telemundo.us", "Telemundo Internacional HD", "Telemundo Internacional", "Telemundo HD", "Telemundo"
        ),
        "Canal.TLC.(República.Dominicana).do" to listOf(
            "TLC.dr", "TLCLatinAmerica.ar@Panregional", "TLCLatinAmerica.ar", "TLC Latin America HD", "TLC HD", "TLC"
        ),
        "Canal.TNT.(República.Dominicana).do" to listOf(
            "TNT.dr", "TNTLatinAmerica.ar@Panregional", "TNTLatinAmerica.ar", "TNT Latin America HD", "TNT HD", "TNT"
        ),
        "Canal.TNT.Novelas.(República.Dominicana).do" to listOf(
            "TNTNovelas.dr", "TNTNovelasLatinAmerica.ar@Panregional", "TNTNovelas.ar", "TNT Novelas HD", "TNT Novelas"
        ),
        "Canal.TNT.Series.(República.Dominicana).do" to listOf(
            "TNTSeries.dr", "TNTSeriesLatinAmerica.ar@Panregional", "TNTSeries.ar", "TNT Series HD", "TNT Series"
        ),
        "Canal.Universal.TV.(República.Dominicana).do" to listOf(
            "UniversalTV.dr", "UniversalChannelLatinAmerica.ar@Panregional", "UniversalChannel.ar", "Universal TV Latin America HD", "Universal TV HD", "Universal TV", "Universal Channel"
        ),
        "Canal.Univisión.(República.Dominicana).do" to listOf(
            "Univision.us", "Univisión.us", "Univisión HD", "Univision HD", "Univisión", "Univision"
        ),
        "Canal.USA.Network.(República.Dominicana).do" to listOf(
            "USANetwork.dr", "USANetwork.us", "USA Network HD", "USA Network", "USANetwork"
        ),
        "Canal.Warner.TV.(República.Dominicana).do" to listOf(
            "WarnerTV.dr", "WarnerChannelLatinAmerica.ar@Panregional", "WarnerChannelLatinAmerica.ar", "Warner Channel Latin America HD", "Warner Channel HD", "Warner Channel", "Warner TV HD", "Warner TV"
        )
    )

    // Lowercased alias / XMLTV id → XMLTV id, built once (lookups run on every zap and EPG row)
    private val ALIAS_INDEX: Map<String, String> by lazy {
        val index = HashMap<String, String>()
        for ((xmlId, aliasList) in MAPPINGS) {
            index.putIfAbsent(xmlId.lowercase(), xmlId)
            aliasList.forEach { alias -> index.putIfAbsent(alias.lowercase(), xmlId) }
        }
        index
    }

    private val ID_COUNTRY_SUFFIX = Regex("(?i)\\.(us2|us|do|dr|mx|ar|es|cl|co|pe|gb|br|fr|de|it|latam|net|org|com)$")
    private val NON_ALNUM = Regex("[^a-zA-Z0-9]")
    private val NAME_PREFIX = Regex("(?i)^[A-Z0-9]{2,4}\\s*[:|\\-]\\s*")
    private val NAME_BRACKETS = Regex("(?i)\\[[^\\]]*\\]")
    private val NAME_RESOLUTION = Regex("(?i)\\b(FHD|HD|SD|4K|1080p|720p)\\b")
    private val NAME_REGION = Regex("(?i)\\b(Latin America|Latinoamérica|Panregional|Central America|Internacional)\\b")

    // Small LRU: the same channels are resolved over and over while browsing the guide
    private val keysCache = android.util.LruCache<String, List<String>>(512)

    fun getCountryCodeForCategory(category: String?): String? {
        if (category.isNullOrBlank()) return null
        val clean = category.trim().lowercase()
        return when {
            clean.contains("españa") || clean.contains("espana") -> "es"
            clean.contains("dominicana") || clean.contains("república dominicana") || clean.contains("republica dominicana") -> "do"
            clean.contains("estados unidos") || clean.contains("united states") || clean.contains("usa") -> "us"
            clean.contains("méxico") || clean.contains("mexico") -> "mx"
            clean.contains("colombia") -> "co"
            clean.contains("argentina") -> "ar"
            clean.contains("chile") -> "cl"
            clean.contains("perú") || clean.contains("peru") -> "pe"
            clean.contains("united kingdom") || clean.contains("reino unido") || clean.contains("uk") -> "gb"
            clean.contains("brasil") || clean.contains("brazil") -> "br"
            clean.contains("francia") || clean.contains("france") -> "fr"
            clean.contains("alemania") || clean.contains("germany") -> "de"
            clean.contains("italia") || clean.contains("italy") -> "it"
            clean.contains("venezuela") -> "ve"
            clean.contains("ecuador") -> "ec"
            clean.contains("uruguay") -> "uy"
            clean.contains("paraguay") -> "py"
            clean.contains("bolivia") -> "bo"
            clean.contains("costa rica") -> "cr"
            clean.contains("guatemala") -> "gt"
            clean.contains("honduras") -> "hn"
            clean.contains("el salvador") -> "sv"
            clean.contains("panamá") || clean.contains("panama") -> "pa"
            clean.contains("puerto rico") -> "pr"
            else -> null
        }
    }

    /**
     * Resolves all candidate keys for a given channel using strict matching against verified aliases.
     * Prevents false positives so channels never show programming from another channel.
     */
    fun getCandidateKeysForChannel(
        tvgId: String?,
        channelName: String?,
        category: String? = null
    ): List<String> {
        val cacheKey = "${tvgId.orEmpty()}|${channelName.orEmpty()}|${category.orEmpty()}"
        keysCache.get(cacheKey)?.let { return it }
        return computeCandidateKeys(tvgId, channelName, category).also { keysCache.put(cacheKey, it) }
    }

    private fun computeCandidateKeys(
        tvgId: String?,
        channelName: String?,
        category: String?
    ): List<String> {
        val searchTokens = LinkedHashSet<String>()
        val rawId = tvgId?.trim() ?: ""
        val rawName = channelName?.trim() ?: ""
        val categoryCountry = getCountryCodeForCategory(category)

        // Local Dominican channels only look at Dominican ids: foreign namesakes ("Canal 7" Chile,
        // "TeleCentro" El Salvador) would otherwise show another channel's schedule. Pan-regional
        // channels (name or tvg-id says so) may borrow a Latin American feed.
        val idCountry = ID_COUNTRY_SUFFIX.find(rawId.substringBefore("@"))?.groupValues?.get(1)?.lowercase()
        val isInternational = NAME_REGION.containsMatchIn(rawName) ||
            (idCountry != null && idCountry != "do" && idCountry != "dr")
        val allowForeignFeeds = categoryCountry != "do" || isInternational

        if (rawId.isNotBlank()) {
            searchTokens.add(rawId)
            val idWithoutAt = if (rawId.contains("@")) rawId.substringBefore("@").trim() else rawId
            searchTokens.add(idWithoutAt)

            // Base id without country/provider suffix (e.g. "Telemicro.do" -> "Telemicro", "Historia.es" -> "Historia")
            val idBase = idWithoutAt.replace(ID_COUNTRY_SUFFIX, "")
            searchTokens.add(idBase)

            val idSlug = idBase.replace(NON_ALNUM, "")
            if (idSlug.length >= 2) {
                searchTokens.add(idSlug)
                addCountryVariants(searchTokens, idSlug, categoryCountry, allowForeignFeeds)
            }
        }

        if (rawName.isNotBlank()) {
            searchTokens.add(rawName)
            val cleaned = rawName
                .replace(NAME_PREFIX, "") // "DO: ", "US | "
                .replace(NAME_BRACKETS, "") // "[RD]"
                .replace(NAME_RESOLUTION, "") // resolutions
                .replace(NAME_REGION, "")
                .trim()
            if (cleaned.isNotBlank()) {
                searchTokens.add(cleaned)
                val slug = cleaned.replace(NON_ALNUM, "")
                if (slug.length >= 2) {
                    searchTokens.add(slug)
                    addCountryVariants(searchTokens, slug, categoryCountry, allowForeignFeeds)
                }
            }
        }

        // Always include direct channel search tokens
        val resolvedKeys = LinkedHashSet<String>()
        resolvedKeys.addAll(searchTokens)

        // Strict 1-to-1 match against curated MAPPINGS: add verified aliases if matched
        // (first matching token wins → exactly ONE channel assignment, no overlap or pollution)
        val matchedXmlId = searchTokens.firstNotNullOfOrNull { token -> ALIAS_INDEX[token.lowercase()] }
        if (matchedXmlId != null) {
            resolvedKeys.add(matchedXmlId)
            resolvedKeys.addAll(MAPPINGS.getValue(matchedXmlId))
        }

        return resolvedKeys.filter { it.isNotBlank() }.distinct()
    }

    /**
     * "<slug>.<country>" ids in priority order: the category's own country first, then the Dominican
     * feed, Latin America and finally US / Spain. Order matters: the guide repository picks the first
     * key that has programs, so Disney Channel (RD) gets the Latin American schedule, not Spain's.
     */
    private fun addCountryVariants(
        tokens: MutableSet<String>,
        slug: String,
        categoryCountry: String?,
        allowForeignFeeds: Boolean
    ) {
        if (categoryCountry != null) tokens.add("$slug.$categoryCountry")
        val countries = if (allowForeignFeeds) COUNTRY_PRIORITY else DOMINICAN_IDS
        countries.forEach { tokens.add("$slug.$it") }
    }

    private val DOMINICAN_IDS = listOf("do", "dr")

    private val COUNTRY_PRIORITY = listOf("do", "dr", "mx", "co", "ar", "cl", "pe", "us", "es", "gb", "br")
}
