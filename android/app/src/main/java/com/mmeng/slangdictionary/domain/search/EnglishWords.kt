package com.mmeng.slangdictionary.domain.search

/** Connects the English word someone types to the form the dictionary uses: ate -> eat, mum -> mother. */
internal object EnglishWords {

    /** Small words that say little about what is being looked up inside a longer phrase. */
    private val FILLER = (
        "a an the i im ive ill you your youre he she it its we they me my him her us them is am are was were be been " +
            "do does did to of in on at for with and or so very too really much please this that some any will would can could"
        ).split(" ").toSet()

    private val IRREGULAR: Map<String, String> = table(
        """
        eat:ate,eaten; run:ran; go:went,gone,goes; buy:bought; sell:sold; child:children; man:men; woman:women
        sleep:slept; drink:drank,drunk; speak:spoke,spoken; say:said; tell:told; think:thought; know:knew,known
        make:made; take:took,taken; give:gave,given; find:found; lose:lost; drive:drove,driven; write:wrote,written
        teach:taught; learn:learnt; feel:felt; forget:forgot,forgotten; foot:feet; tooth:teeth; mouse:mice; wife:wives
        knife:knives; life:lives; leaf:leaves; come:came; see:saw,seen; get:got,gotten; do:did,done,does
        have:has,had; be:was,were,been,is,are,am; hear:heard; meet:met; pay:paid; send:sent; spend:spent; sit:sat
        stand:stood; understand:understood; win:won; wear:wore,worn; break:broke,broken; choose:chose,chosen
        steal:stole,stolen; swim:swam,swum; sing:sang,sung; begin:began,begun; fall:fell,fallen; fly:flew,flown
        grow:grew,grown; throw:threw,thrown; draw:drew,drawn; ride:rode,ridden; rise:rose,risen; wake:woke,woken
        bite:bit,bitten; hide:hid,hidden; catch:caught; bring:brought; fight:fought; build:built; burn:burnt
        dream:dreamt; hold:held; keep:kept; lend:lent; light:lit; mean:meant; shoot:shot; sweep:swept; good:better,best
        bad:worse,worst; person:people; tomato:tomatoes; potato:potatoes; die:died,dying; lie:lied,lying; tie:tying
        """
    )

    /** Everyday synonyms and spellings, pointing at a word that is a dictionary headword. */
    private val SYNONYMS: Map<String, String> = table(
        """
        start:begin,commence; big:large,huge,giant,enormous; small:tiny,little; mother:mum,mummy,mama,mommy
        father:papa,daddy,pa; child:baby,kiddo; refrigerator:fridge; phone:cellphone,mobile,telephone,smartphone,cell
        movie:cinema,films; beautiful:gorgeous,attractive,pretty; angry:upset,mad,annoyed; intelligent:clever,bright
        foolish:stupid,silly,idiot,dumb; rich:wealthy; poor:needy; fast:rapid,speedy,quick; quiet:silent,calm
        noisy:loud; sick:ill,unwell; buy:purchase; toilet:restroom,washroom,wc,loo; dinner:supper; car:automobile,vehicle
        bicycle:bike,cycle; airplane:plane,aeroplane,flight,aircraft; salary:wage,income,pay,earnings; job:career,occupation
        university:college; boss:chief; coworker:teammate; garbage:rubbish,litter,waste; candy:sweets; taxi:cab
        apartment:flat,condo; trousers:pants,jeans; movie:film; holiday:vacation; delicious:tasty,yummy; friend:mate,pal
        scared:frightened,terrified,fear; worried:anxious,nervous; tired:exhausted,weary,sleepy; pain:hurt,ache
        finish:complete,end,done; repair:fix,mend; speak:talk; photo:picture,image,photograph; gift:present; ship:vessel
        elevator:lift; color:colour; neighbor:neighbour; favorite:favourite; shop:store; police:policeman,policewoman
        mathematics:maths,math; tv:television,telly; drunk:tipsy; correct:right; wrong:incorrect,false; difficult:hard,tough
        important:crucial; strange:weird,odd; garbage:trash; exam:test; perhaps:maybe; possible:perhaps; funny:hilarious
        sad:unhappy,miserable; happy:joyful,cheerful,delighted; hug:cuddle,embrace; scold:nag; thief:robber,burglar
        doctor:physician; medicine:drug,pill,tablet,medication; pharmacy:drugstore,chemist; cook:chef; alone:lonely
        money:cash; cheap:inexpensive,affordable; expensive:costly,pricey; hello:hi,hey; goodbye:bye,farewell
        thank:thanks,thankyou; sorry:apologize,apologise,apology; help:assist,aid; choose:select,pick; need:require
        want:desire,wish; hate:dislike,detest; like:enjoy; love:adore; look:view; arrive:reach; return:comeback
        """
    )

    private fun table(text: String): Map<String, String> =
        text.split(';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { line ->
            val (base, forms) = line.split(':')
            forms.split(',').map { it.trim() to base }
        }.toMap()

    fun isFiller(word: String): Boolean = word in FILLER

    fun contentWords(words: List<String>): List<String> = words.filterNot { it in FILLER }.ifEmpty { words }

    /** [word] and the plainer words it may be a form of. Guesses that are not real words match nothing. */
    fun baseForms(word: String): Set<String> = buildSet {
        add(word)
        if (word in NOT_INFLECTED) return@buildSet
        IRREGULAR[word]?.let(::add)
        fun addStem(stem: String) {
            if (stem.length < 2 || stem.none { it in "aeiouy" }) return
            add(stem)
            add(stem + "e")
            if (stem.length > 3 && stem.last() == stem[stem.length - 2]) add(stem.dropLast(1))
        }
        when {
            word.endsWith("ies") && word.length > 4 -> add(word.dropLast(3) + "y")
            word.endsWith("es") && word.length > 4 -> { add(word.dropLast(2)); add(word.dropLast(1)) }
            word.endsWith("s") && !word.endsWith("ss") && word.length > 3 -> add(word.dropLast(1))
            word.endsWith("ied") && word.length > 4 -> add(word.dropLast(3) + "y")
            word.endsWith("ed") && word.length > 4 -> addStem(word.dropLast(2))
            word.endsWith("ing") && word.length > 5 -> addStem(word.dropLast(3))
            word.endsWith("ily") && word.length > 5 -> add(word.dropLast(3) + "y")
            word.endsWith("ly") && word.length > 4 -> add(word.dropLast(2))
        }
    }

    /** cheaper, biggest -> cheap, big. Only for adjectives: a corner is not "more corn". */
    fun adjectiveBases(word: String): Set<String> {
        val stem = when {
            word.endsWith("er") && word.length > 4 -> word.dropLast(2)
            word.endsWith("est") && word.length > 5 -> word.dropLast(3)
            else -> return emptySet()
        }
        return buildSet {
            add(stem)
            add(stem + "e")
            if (stem.endsWith("i")) add(stem.dropLast(1) + "y")
            if (stem.last() == stem.getOrNull(stem.length - 2)) add(stem.dropLast(1))
        }
    }

    fun synonymsOf(word: String): Set<String> = baseForms(word).mapNotNull { SYNONYMS[it] }.toSet()

    /** The word an irregular form belongs to: ate -> eat, has -> have. Null for any other word. */
    fun irregularBaseOf(word: String): String? = IRREGULAR[word]

    /** Forms that point at [base], including the irregular ones. Used to find a word's other tenses. */
    fun formsOf(base: String): Set<String> = buildSet {
        FORMS_OF[base]?.let(::addAll)
        if (base.length > 2) {
            add(if (base.endsWith('e')) base + "d" else base + "ed")
            add(base + "ing")
            add(base + "s")
        }
    }

    private val FORMS_OF: Map<String, Set<String>> by lazy {
        buildMap<String, MutableSet<String>> {
            for ((form, base) in IRREGULAR) getOrPut(base) { mutableSetOf() }.add(form)
        }.mapValues { (_, forms) -> forms.toSet() }
    }

    private val NOT_INFLECTED = setOf("rose", "news", "this", "his", "always", "perhaps", "during", "evening", "morning", "something", "nothing", "anything", "everything")
}
