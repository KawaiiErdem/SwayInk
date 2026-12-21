package com.swayink.studio.templates

object OfflineTemplateLibrary {

    val all: List<DrawingTemplate> by lazy { buildAll500() }

    fun filter(
        category: TemplateCategory = TemplateCategory.ALL,
        query: String = ""
    ): List<DrawingTemplate> {
        val q = query.trim().lowercase()
        return all.filter { tpl ->
            val catOk = category == TemplateCategory.ALL || tpl.category == category
            val qOk = q.isEmpty() ||
                tpl.titleTr.lowercase().contains(q) ||
                tpl.category.labelTr.lowercase().contains(q) ||
                tpl.tags.any { it.lowercase().contains(q) }
            catOk && qOk
        }
    }

    private fun tpl(
        id: String,
        titleTr: String,
        category: TemplateCategory,
        tags: List<String>,
        ops: () -> List<TemplateOp>
    ): DrawingTemplate = DrawingTemplate(
        id = id,
        titleTr = titleTr,
        category = category,
        tags = tags,
        source = TemplateSource.OFFLINE,
        canvasWidth = 1024,
        canvasHeight = 1024,
        license = "SwayInk CC0",
        sourceName = "SwayInk Dahili",
        opsProvider = ops
    )

    private fun buildAll500(): List<DrawingTemplate> {
        val out = ArrayList<DrawingTemplate>(500)

        // 1. ANIME & KARAKTER (70)
        val animeHeads = listOf(
            "Anime Yüz Oranı - Önden", "Anime Yüz Oranı - 3/4 Sol", "Anime Yüz Oranı - 3/4 Sağ",
            "Anime Profil - Sol Bakış", "Anime Profil - Sağ Bakış", "Anime Baş - Aşağı Bakış",
            "Anime Baş - Yukarı Bakış", "Anime Baş - Eğik Duruş", "Chibi Yuvarlak Yüz",
            "Shonen Keskin Çene", "Shojo Zarif Yüz", "Çocuk Karakter Baş Oranı",
            "Genç Karakter Baş Oranı", "Dinamik Anime Çene Rehberi"
        )
        animeHeads.forEachIndexed { i, title ->
            out += tpl("offline_anime_h_$i", title, TemplateCategory.ANIME, listOf("anime", "yüz", "baş", "oran")) {
                OfflineTemplateDrawers.animeHead(i)
            }
        }
        val animeEyes = listOf(
            "Shojo Büyük Anime Gözü", "Shonen Keskin Göz", "Kedi Gözü Eskizi",
            "Tilki Gözü Çizimi", "Sakin Yorgun Göz", "Neşeli Kapalı Göz",
            "Şaşkın Anime Gözü", "Kararlı Bakış Gözü", "Yaşlı Duygusal Göz",
            "Uzun Kirpikli Göz", "Çift Parıltılı Göz", "Chibi Yuvarlak Göz",
            "Gözlüklü Anime Gözü", "Profil Yandan Göz"
        )
        animeEyes.forEachIndexed { i, title ->
            out += tpl("offline_anime_e_$i", title, TemplateCategory.ANIME, listOf("anime", "göz", "bakış")) {
                OfflineTemplateDrawers.animeEye(i)
            }
        }
        val animeHairs = listOf(
            "Küt Kesim Saç Çerçevesi", "Uzun Dalgalı Saç", "Yüksek At Kuyruğu",
            "İki Örgülü Saç", "Dikenli Shonen Saç", "Kaküllü Kısa Saç",
            "Topuzlu Saç Modeli", "Kıvırcık Hacimli Saç", "Rüzgarda Dalgalanan Saç",
            "Gülümseyen Karakter İfadesi", "Kırgın İfade Eskizi", "Ciddi İfade Eskizi",
            "Şaşkın Ağız İfadesi", "Göz Kırpan Anime İfadesi"
        )
        animeHairs.forEachIndexed { i, title ->
            out += tpl("offline_anime_s_$i", title, TemplateCategory.ANIME, listOf("anime", "saç", "ifade", "karakter")) {
                OfflineTemplateDrawers.animeHairAndExpr(i)
            }
        }
        val animePoses = listOf(
            "Ayakta Duruş Mankeni", "Yürüyen Poz Eskizi", "Koşan Aksiyon Pozu",
            "Zıplayan Dinamik Poz", "Oturan Karakter Pozu", "El Sallayan Poz",
            "Düşünen Duruş Pozu", "Kılıç Tutuş Aksiyonu", "Chibi Ayakta Pozu",
            "Chibi Zıplayan Poz", "Chibi Oturan Poz", "Çizgi Aksiyon Eğrisi",
            "Yan Profil Duruş", "Dinamik Kahraman Pozu"
        )
        animePoses.forEachIndexed { i, title ->
            out += tpl("offline_anime_p_$i", title, TemplateCategory.ANIME, listOf("anime", "poz", "manken", "vücut")) {
                OfflineTemplateDrawers.poseMannequin(i)
            }
        }
        val animeHands = listOf(
            "Açık Avuç El Çizimi", "Sıkılı Yumruk Eskizi", "Zafer İşareti Eli",
            "Kalp Yapan Eller", "Kurdeleli Saç Tokası", "Başparmak Yukarı Eli",
            "Kedi Kulağı Bandı", "El Eskizi - Perspektif 1", "El Eskizi - Yumruk Aksiyon",
            "El Eskizi - Barış İşareti", "İkili Kalp Aksesuarı", "Büyük Kurdele Çizimi",
            "Gözlük ve El Çalışması", "Tilki Maskesi Kulağı"
        )
        animeHands.forEachIndexed { i, title ->
            out += tpl("offline_anime_a_$i", title, TemplateCategory.ANIME, listOf("anime", "el", "aksesuar")) {
                OfflineTemplateDrawers.handAndAccessory(i)
            }
        }

        // 2. EV & MIMARI (65)
        val houses = listOf(
            "Klasik Çatılı Ev", "Bahçeli Villa", "Kır Kulübesi", "Modern Küp Ev",
            "Kubbe Çatılı Ev", "Bacalı Köy Evi", "Pagoda Çatılı Çay Evi", "Taş Çiftlik Evi",
            "Teraslı Şehir Evi", "Mantar Masal Evi", "Yuvarlak Hobbit Evi", "İki Katlı Aile Evi",
            "Ahşap Dağ Kabini", "Düz Çatılı Stüdyo", "Çitli Bahçe Evi"
        )
        houses.forEachIndexed { i, title ->
            out += tpl("offline_arch_h_$i", title, TemplateCategory.ARCHITECTURE, listOf("ev", "bina", "mimari", "çatı")) {
                OfflineTemplateDrawers.house(i)
            }
        }
        val landmarks = listOf(
            "Üç Katlı Japon Pagoda", "Ortaçağ Şatosu", "Sahil Deniz Feneri", "Hollanda Yel Değirmeni",
            "Taş Kemer Köprü", "Dört Katlı Pagoda", "İkiz Kuleli Kale", "Işıklı Deniz Feneri",
            "Yamaç Değirmeni", "Park Kemer Köprüsü", "Beş Katlı Tapınak", "Büyük Şato Cephesi",
            "Fırtına Feneri", "Bahçe Değirmeni", "Torii Tarzı Köprü",
            "Saat Kulesi Silüeti", "Gözlemevi Kubbesi", "Kale Burcu Detayı", "Sera Cam Köprüsü",
            "Çift Kemerli Köprü", "Sarmal Kule", "Masal Kalesi", "Ada Feneri", "Kır Değirmeni", "Köprü Korkulukları"
        )
        landmarks.forEachIndexed { i, title ->
            out += tpl("offline_arch_l_$i", title, TemplateCategory.ARCHITECTURE, listOf("mimari", "yapı", "kule", "kale", "köprü")) {
                OfflineTemplateDrawers.landmark(i)
            }
        }
        val streets = listOf(
            "Yatak Odası Pencere Köşesi", "Fırın ve Kafe Sokağı", "Çalışma Masası Odası", "Apartman Sırası",
            "Perdeli Geniş Pencere", "Kitapçı Vitrini", "Kitaplıklı Duvar Köşesi", "Tenteli Dükkanlar",
            "Balkonlu Oda Penceresi", "Kafe Cephe Sırası", "Çatı Pencereli Oda", "Şehir Caddesi",
            "Mutfak Rafı Duvarı", "Küçük Kasaba Sokağı", "Okul Pencere Görünümü", "Dükkan Tabelalı Sıra",
            "Sakin Çalışma Köşesi", "Pastane Vitrini", "Işıklı Oda İçi", "Üçlü Bina Cephesi",
            "Geniş Perdeli Salon", "Butik Sokak Cephesi", "Minimal Oda Eskizi", "Çift Bina Görünümü", "Pencereli Duvar"
        )
        streets.forEachIndexed { i, title ->
            out += tpl("offline_arch_s_$i", title, TemplateCategory.ARCHITECTURE, listOf("oda", "sokak", "pencere", "iç mekan")) {
                OfflineTemplateDrawers.streetAndInterior(i)
            }
        }

        // 3. HAYVANLAR (65)
        val animalNames = listOf(
            "Sevimli Kedi Yüzü", "Uzun Kulaklı Tavşan", "Bilge Baykuş", "Klasik Kelebek",
            "Balonlu Japon Balığı", "Küçük Tek Boynuzlu", "Tilki Yüzü Çizimi", "Panda Yüzü",
            "Yavru Penguen", "Noktalı Kelebek", "Şişkin Balina", "Yavru Ejderha",
            "Shiba Köpek Yüzü", "Boz Ayı Yüzü", "Kuğu Silüeti", "Geniş Kanatlı Kelebek",
            "Gülümseyen Yunus", "Sevimli Dinozor", "Sivri Kulaklı Kedi", "Sarkık Tavşan",
            "Çift Gözlü Baykuş", "Zarif Kelebek", "Akvaryum Balığı", "Uzun Boyunlu Dino",
            "Yavru Kedi Portresi", "Ayıcık Yüzü", "Serçe Kuşu", "Bahçe Kelebeği",
            "Palyaço Balığı", "Fantastik Ejderha", "Orman Tilkisi", "Bambu Pandası",
            "Ördek Yavrusu", "Çift Halkalı Kelebek", "Okyanus Balinası", "Sihirli Unicorn",
            "Evcil Kedi Eskizi", "Kutup Tavşanı", "Gece Baykuşu", "İri Kelebek Deseni",
            "Mercan Balığı", "Dinozor Boyama", "Siyah Kulaklı Kedi", "Koala Yüzü",
            "Şirin Penguen", "Bahar Kelebeği", "Yunus Dalışı", "Minik T-Rex",
            "Uyuyan Kedi Yüzü", "Beyaz Tavşan", "Papağan Eskizi", "Simetrik Kelebek",
            "Mavi Balina", "Kanatlı Ejderha", "Köpek Yavrusu", "Oyuncak Ayı",
            "Minik Baykuş", "Kır Kelebeği", "Deniz Balığı", "Kuzey Tilkisi",
            "Kral Aslan Silüet", "Yavru Koala", "Bahçe Kuşu", "Çiçekli Kelebek", "Şirin Deniz Canlısı"
        )
        animalNames.forEachIndexed { i, title ->
            out += tpl("offline_anim_$i", title, TemplateCategory.ANIMALS, listOf("hayvan", "boyama", "doğa", "sevimli")) {
                OfflineTemplateDrawers.animal(i)
            }
        }

        // 4. DOGA & BITKILER (65)
        val natureNames = listOf(
            "Beş Yapraklı Papatya", "Çam Ağacı Eskizi", "Daire İçinde Dağ Manzarası", "Işınlı Parlak Güneş",
            "Yedi Yapraklı Çiçek", "Çift Kollu Kaktüs", "Dolunaylı Dağlar", "Altı Köşeli Kar Tanesi",
            "Dokuz Yapraklı Ayçiçeği", "Benekli Orman Mantarı", "Göl ve Dağ Manzarası", "On Kollu Güneş",
            "Sakura Çiçeği Taslağı", "Yılbaşı Çam Ağacı", "Güneşli Tepe Çizimi", "Kristal Kar Tanesi",
            "On Bir Yapraklı Çiçek", "Çöl Kaktüsü", "Sakin Deniz ve Güneş", "On İki Işınlı Güneş",
            "Büyük Yapraklı Papatya", "Kırmızı Şapkalı Mantar", "Vadi Manzarası", "Zarif Kar Tanesi",
            "Gül Yaprağı Çizimi", "Genç Çam Ağacı", "Ay Işıklı Gökyüzü", "Sekiz Işınlı Güneş",
            "Lotus Çiçeği Eskizi", "Saksı Kaktüsü", "Bulutsuz Zirve", "Kış Kar Tanesi",
            "Kır Çiçeği Taslağı", "Orman Mantar Şapkası", "Yüzen Ada Manzarası", "Sabah Güneşi",
            "Sümbül Çiçeği", "Ulu Çam Ağacı", "Göl Kenarı Dağlar", "Kuzey Kar Tanesi",
            "Papatya Boyama Sayfası", "İkili Kaktüs", "Kıyı Manzarası", "Büyük Güneş",
            "On Üç Yapraklı Çiçek", "Dev Mantar", "Yansımalı Göl", "Buz Kristali",
            "Lale Tarzı Çiçek", "Sırt Çam Ağacı", "İkiz Tepe Manzarası", "Öğle Güneşi",
            "Gelincik Çiçeği", "Çiçekli Kaktüs", "Deniz Ufuk Çizgisi", "Kar Kristali 2",
            "Bahar Çiçeği", "Orman Ağacı", "Kızıl Günbatımı", "Altın Güneş",
            "Orkide Taslağı", "Minik Mantar", "Dağ Eteği", "İnce Kar Tanesi", "Kır Papatyası"
        )
        natureNames.forEachIndexed { i, title ->
            out += tpl("offline_nat_$i", title, TemplateCategory.NATURE, listOf("doğa", "çiçek", "ağaç", "manzara")) {
                OfflineTemplateDrawers.nature(i)
            }
        }

        // 5. MANDALA & BOYAMA (65: 45 parametric mandalas + 20 geometric)
        val petalCounts = listOf(6, 8, 10, 12, 16)
        val ringCounts = listOf(3, 4, 5)
        val motifLabels = listOf("Lotus", "Halkalı", "Elmas", "Işınlı", "Dalgalı")
        var mIdx = 0
        for (p in petalCounts) {
            for (r in ringCounts) {
                for (m in 0..2) {
                    val motif = (m + p + r) % 5
                    val title = "${motifLabels[motif]} Mandala ($p Yaprak, $r Halka) #${mIdx + 1}"
                    out += tpl("offline_mandala_$mIdx", title, TemplateCategory.MANDALA, listOf("mandala", "boyama", "simetri", "desen")) {
                        OfflineTemplateDrawers.mandala(p, r, motif)
                    }
                    mIdx++
                }
            }
        }
        val geoNames = listOf(
            "Vitray Yıldız Boyama", "Dalga Mozaik Deseni", "Bal Peteği Boyama", "Baklava Dilimi Desen",
            "Yedi Köşeli Vitray", "Kemer Dalga Sayfası", "Altıgen Izgara Desen", "Çapraz Kare Mozaik",
            "Sekiz Köşeli Rozet", "Japon Seigaiha Dalgası", "Arı Kovanı Deseni", "Klasik Yorgan Deseni",
            "On Köşeli Yıldız Vitray", "Katmanlı Dalga Çizgisi", "Büyük Bal Peteği", "Diyagonal Kafes Desen",
            "Güneş Vitray Penceresi", "İnci Dalga Boyama", "Geometrik Kovan", "Simetrik Elmas Sayfa"
        )
        geoNames.forEachIndexed { i, title ->
            out += tpl("offline_geo_$i", title, TemplateCategory.MANDALA, listOf("desen", "geometrik", "boyama", "mozaik")) {
                OfflineTemplateDrawers.geometricPattern(i)
            }
        }

        // 6. ESYA & GUNLUK HAYAT (60)
        val objNames = listOf(
            "Sıcak Kahve Fincanı", "Çikolatalı Donut", "Retro Fotoğraf Makinesi", "Uzay Roketi",
            "Akustik Gitar", "Çay Kupa Bardağı", "Külah Dondurma", "Klasik Kamera",
            "Ay Roketi Eskizi", "Müzik Gitarı", "Porselen Çaydanlık", "Süslemeli Donut",
            "Büyük Lensli Kamera", "Kapsül Roket", "Halkalı Gitar", "Kupa ve Buhar",
            "İki Toplu Dondurma", "Dijital Kamera", "Yıldız Roketi", "Gitar Gövdesi",
            "Sabah Kahvesi Kupası", "Glazürlü Donut", "Analog Kamera", "Kuyruklu Roket",
            "Klasik Gitar", "Sütlü Kahve Fincanı", "Vanilya Dondurma", "Gezi Kamerası",
            "Keşif Roketi", "Sahnede Gitar", "Kış Çayı Kupası", "Şekerli Donut",
            "Aynasız Kamera", "Mini Roket", "Halk Müziği Gitarı", "Seramik Kupa",
            "Karamel Dondurma", "Stüdyo Kamerası", "İkiz Kanatlı Roket", "İnce Saplı Gitar",
            "Bitki Çayı Fincanı", "Çilekli Donut", "Polaroid Tarzı Kamera", "Uzay Aracı",
            "Büyük Akustik Gitar", "Büyük Kupa Eskizi", "Üçgen Külah Dondurma", "Cep Kamerası",
            "Macera Roketi", "Telli Çalgı Eskizi", "Türk Kahvesi Kupası", "Sade Donut Boyama",
            "Objektif Kamera", "Atmosfer Roketi", "Gitar Silüeti", "Tasarım Kupa",
            "Yaz Dondurması", "Koleksiyon Kamerası", "Galaksi Roketi", "Genç Gitar Eskizi"
        )
        objNames.forEachIndexed { i, title ->
            out += tpl("offline_obj_$i", title, TemplateCategory.OBJECTS, listOf("eşya", "obje", "günlük", "boyama")) {
                OfflineTemplateDrawers.dailyObject(i)
            }
        }

        // 7. KAWAII & CIZGI (55)
        val kawaiiNames = listOf(
            "Gülen Pofuduk Bulut", "Göz Kırpan Yıldız", "Mutlu Kalp", "Uyuyan Çilek",
            "Kedi Ağızlı Hayalet", "Gülen Yuvarlak Yüz", "Göz Kırpan Bulut", "Mutlu Parlak Yıldız",
            "Uyuyan Tatlı Kalp", "Sevimli Çilek", "Gülen Mini Hayalet", "Göz Kırpan Moçi",
            "Mutlu Bulutcuk", "Uyuyan Yıldız", "Tatlı Kalp Yüz", "Gülen Meyve",
            "Göz Kırpan Hayalet", "Mutlu Şeker Topu", "Uyuyan Bulut", "Kedi Ağızlı Yıldız",
            "Gülen Kalp", "Göz Kırpan Çilek", "Mutlu Hayalet", "Uyuyan Kurabiye",
            "Kedi Ağızlı Bulut", "Gülen Yıldız", "Göz Kırpan Kalp", "Mutlu Çilek",
            "Uyuyan Hayalet", "Kedi Ağızlı Moçi", "Gülen Pamuk Bulut", "Göz Kırpan Şans Yıldızı",
            "Mutlu Aşk Kalbi", "Uyuyan Orman Meyvesi", "Kedi Ağızlı Ruh", "Gülen Güneş Topu",
            "Göz Kırpan Gökyüzü Bulutu", "Mutlu Gece Yıldızı", "Uyuyan Mini Kalp", "Kedi Ağızlı Çilek",
            "Gülen Sevimli Hayalet", "Göz Kırpan Kurabiye", "Mutlu Rüzgar Bulutu", "Uyuyan Kuyruklu Yıldız",
            "Kedi Ağızlı Kalp", "Gülen Tatlı Çilek", "Göz Kırpan Şeker Hayalet", "Mutlu Balon Yüz",
            "Uyuyan Bulut Yastık", "Kedi Ağızlı Yıldızcık", "Gülen Kalp Rozeti", "Göz Kırpan Meyve",
            "Mutlu Küçük Hayalet", "Uyuyan Top Karakter", "Kedi Ağızlı Bulutçuk"
        )
        kawaiiNames.forEachIndexed { i, title ->
            out += tpl("offline_kawaii_$i", title, TemplateCategory.KAWAII, listOf("kawaii", "sevimli", "çizgi", "yüz")) {
                OfflineTemplateDrawers.kawaiiItem(i)
            }
        }

        // 8. REHBER & IZGARA (55)
        val guideNames = listOf(
            "1 Noktalı Perspektif (Merkez)", "2'li Yatay Çizgi Roman Paneli", "Üçler Kuralı Rehberi", "Kareli Izgara (Orta)",
            "2 Noktalı Perspektif (Orta)", "3'lü Klasik Manga Paneli", "Diyagonal Kompozisyon", "Kareli Izgara (İnce)",
            "1 Noktalı Perspektif (Üst)", "4'lü Eşit Panel Düzeni", "Üçler Kuralı (Odaklı)", "Noktalı Defter Izgarası",
            "2 Noktalı Perspektif (Alt)", "4'lü Manga Akış Paneli", "Merkez Odak Rehberi", "Noktalı Defter (İnce)",
            "1 Noktalı Perspektif (Alt)", "2'li Yatay Storyboard", "Altın Odak Çaprazı", "Konsantrik Polar Izgara",
            "2 Noktalı Perspektif (Üst)", "3'lü Asimetrik Panel", "Dairesel Simetri Rehberi", "Polar Koordinat (İnce)",
            "1 Noktalı Perspektif (Sol)", "4'lü Webtoon Paneli", "Dörtlü Kompozisyon", "Kareli Eskiz Sayfası",
            "2 Noktalı Perspektif (Geniş)", "4'lü Aksiyon Manga", "Çerçeveli Üçler Kuralı", "Kareli Teknik Kağıt",
            "1 Noktalı Perspektif (Sağ)", "2'li Geniş Sahne Paneli", "Sekizli Odak Rehberi", "Noktalı Eskiz Sayfası",
            "2 Noktalı Perspektif (Kuş)", "3'lü Diyalog Paneli", "Üçler + Merkez Rehberi", "Noktalı Plan Sayfası",
            "1 Noktalı Koridor Rehberi", "4'lü Komedi Paneli", "Yatay Denge Rehberi", "Dairesel Teknik Izgara",
            "2 Noktalı Köşe Sokak", "4'lü Hikaye Sayfası", "Dikey Denge Rehberi", "Polar Teknik Sayfa",
            "1 Noktalı Oda Rehberi", "2'li Karşılaştırma Paneli", "Çapraz + Daire Rehberi", "Kareli Perspektif Kağıdı",
            "2 Noktalı Şehir Rehberi", "3'lü Final Paneli", "Konsantrik Merkez Izgara"
        )
        guideNames.forEachIndexed { i, title ->
            out += tpl("offline_guide_$i", title, TemplateCategory.GUIDES, listOf("rehber", "ızgara", "perspektif", "manga", "panel")) {
                OfflineTemplateDrawers.guide(i)
            }
        }

        return out
    }
}
