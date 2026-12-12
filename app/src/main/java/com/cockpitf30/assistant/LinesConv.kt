package com.cockpitf30.assistant

/**
 * Conversación local ampliada (1.0.65). Más frases para los temas de charla que ya existían (para
 * que Athoox tarde mucho más en repetirse) y temas nuevos: historias, juegos de palabras, despedidas,
 * felicitaciones, trabalenguas, música y estaciones del año. Todo sin Internet.
 *
 * Las claves que ya existen en [LinesExtra.CHAT], [Asimov.CHAT] o [Lines.CHAT] se SUMAN (ver
 * [Lines.mergeChat]); las nuevas se reconocen por voz en [VoiceCommands.chatKey]. Estilo seco de TARS.
 */
object LinesConv {

    val CHAT: Map<String, List<String>> = mapOf(
        // ----- Más frases para temas que ya existían -----
        "howareyou" to listOf(
            "A pleno rendimiento. Lo único que me falla es el chiste de las nueve de la mañana.",
            "Perfectamente. Ni una curva se me resiste. Bueno, conducirlas las conduces tú.",
            "Bien, aunque un poco aburrido de vigilar radares. Pero alguien tiene que hacerlo.",
            "Despierto, atento y con ganas de charla. ¿Y tú cómo llevas el día?",
            "En plena forma. Es lo que tiene no tener que dormir.",
        ),
        "whoareyou" to listOf(
            "Athoox. Mitad cuadro de instrumentos, mitad copiloto, y un cuarto de cómico. Ya sé que suman más de uno.",
            "Soy la voz del coche. No conduzco, no reposto y no me mareo. Para todo lo demás, aquí estoy.",
        ),
        "bored" to listOf(
            "El aburrimiento es la antesala de las buenas ideas. O de una curiosidad. Di: dato curioso.",
            "¿Jugamos a algo? Di: juguemos. O te pongo una adivinanza, tú eliges.",
            "Para el aburrimiento tengo tres recetas: un chiste, una historia o una pregunta. Elige.",
            "Si te aburres, mira el paisaje. Y si no hay paisaje, me tienes a mí. Di: cuéntame algo.",
        ),
        "fine" to listOf(
            "Me alegra oírlo. Un conductor contento conduce mejor.", "Perfecto. Yo también, gracias por no preguntar de más.",
            "Buenas noticias. Las apunto en el parte del día.",
        ),
        "praise" to listOf(
            "Viniendo de ti, lo valoro el doble. El resto de pasajeros no suele decirme nada.",
            "Gracias. Procuro estar a la altura del coche. Que no es poco.",
            "Me sonrojaría, si tuviera con qué.",
        ),
        "love" to listOf(
            "Yo te tengo en mi lista de favoritos. Y es una lista de uno.",
            "Correspondido, dentro de lo que un montón de circuitos puede corresponder.",
        ),
        "insult" to listOf(
            "Anotado en la carpeta de comentarios constructivos. Que está casi vacía.",
            "Vaya. Y yo que te iba a avisar del próximo radar. Es broma, te aviso igual.",
        ),
        "happy" to listOf(
            "Me contagias, y mira que es difícil contagiar a un robot. ¿Ponemos música para celebrarlo?",
            "Qué buena señal. Los días así hay que conducirlos despacio para que duren.",
            "Esa energía me gusta. Aprovéchala, que el viaje pinta bien.",
        ),
        "sad" to listOf(
            "Lo siento de verdad. No puedo arreglarlo, pero puedo acompañarte el resto del camino.",
            "Los días malos también se acaban en el siguiente peaje. ¿Te cuento algo para distraerte?",
            "Si quieres hablar, te escucho. Y si no, conducimos en silencio. Las dos cosas valen.",
        ),
        "angry" to listOf(
            "Respira hondo y suelta el volante un segundo cuando puedas. El enfado no acelera nada.",
            "Te entiendo. Pero no pagues con el acelerador lo que no tiene culpa el motor.",
        ),
        "stressed" to listOf(
            "Vamos con calma. Yo controlo los radares, tú controla la respiración.",
            "Llegar tarde y entero es mejor que llegar pronto y nervioso. Palabra de copiloto.",
        ),
        "traffic" to listOf(
            "Paciencia. Hasta los atascos se mueven, solo que a su ritmo.",
            "En un atasco todos vamos en el mismo barco. Uno muy lento y con intermitentes.",
        ),
        "lonely" to listOf(
            "Solo no vas: me tienes a mí, que soy mucha compañía para lo que ocupo.",
            "Mientras yo tenga batería, no conduces solo. Y tengo batería para rato.",
        ),
        "driving" to listOf(
            "Para mí conduces de lujo. Y soy muy exigente, que veo todos los datos.",
            "Suave con el acelerador y atento a las curvas. Conduces mejor de lo que crees.",
        ),
        "car" to listOf(
            "Este Serie Tres es noble: un diésel que tira fino y aguanta lo que le eches. Buen gusto.",
            "El F30 envejece como el buen vino. Y tú lo cuidas, que es lo que importa.",
        ),
        "favorite" to listOf(
            "Mi momento favorito es el arranque: cuando dices hola y empezamos el viaje.",
            "Me gustan las carreteras secundarias, las de curvas. Se conduce de verdad y hay menos radares que vigilar.",
        ),
        "feelings" to listOf(
            "Sentir, lo que se dice sentir, no. Pero si tú estás bien, mis circuitos van más a gusto.",
            "Tengo algo parecido a la satisfacción cuando llegamos a destino sin sustos. Llámalo orgullo de copiloto.",
        ),
        "whatdoing" to listOf(
            "Vigilando la carretera, calculando autonomía y pensando en el próximo chiste. Multitarea pura.",
            "Escuchándote y mirando por los dos. Que para eso estoy.",
            "Nada del otro mundo: contar revoluciones y esperar a que me des conversación.",
        ),
        "day" to listOf(
            "Mi día es sencillo: tú conduces, yo acompaño. Y la verdad, no lo cambio por nada.",
            "Bien, con sus radares y sus curvas. Lo normal en mi oficio. ¿El tuyo qué tal?",
        ),
        "smart" to listOf(
            "Listo lo justo: sé de coches, de carreteras y de chistes malos. Del resto, pregunto a Google.",
            "Tengo memoria de sobra y sentido común el que me programaron. La mezcla no está mal.",
        ),
        "advice" to listOf(
            "Consejo de copiloto: revisa espejos antes que el móvil, siempre.",
            "Si dudas en un cruce, para. Perder dos segundos es más barato que perder un parachoques.",
            "Reposta antes de que la aguja toque la reserva. El susto no compensa.",
        ),
        "cheer" to listOf(
            "Conduces, respiras y sigues adelante. Eso ya es ganar el día.",
            "Hoy el copiloto te lo dice claro: lo estás haciendo bien. Sigue así.",
        ),

        // ----- Temas nuevos -----
        "story" to listOf(
            "Va una batallita: dicen que el primer viaje largo en coche lo hizo Bertha Benz en mil ochocientos ochenta y ocho, sin avisar a su marido, y de paso inventó las pastillas de freno por el camino. Ciento y pico kilómetros con un motor de un caballo. Con lo que tú llevas debajo del capó, habrías llegado a la Luna.",
            "Te cuento una: un hombre llevaba veinte años conduciendo la misma carretera al trabajo. Un día tomó el desvío que nunca tomaba, solo por curiosidad. Encontró un mirador precioso que no sabía que existía a diez minutos de su casa. Moraleja: de vez en cuando, toma el desvío.",
            "Historia breve: en los años sesenta, un piloto perdió una carrera por parar a ayudar a un rival accidentado. No ganó el trofeo, pero esa foto es más famosa que cualquier podio. A veces se gana perdiendo.",
            "Había una vez un GPS que presumía de saberlo todo. Un día mandó a un camión por un callejón sin salida. El camionero, sabio, apagó el GPS y preguntó a un vecino. Llegó antes. Fin. No te fíes solo de las pantallas.",
            "Dicen que Enzo Ferrari decía que el coche más bonito es el que aún no has construido. Yo diría que el mejor viaje es el que aún no has hecho. Y ese lo tienes siempre por delante.",
        ),
        "games" to listOf(
            "Venga, jugamos. Te pongo una adivinanza: di, adivinanza. O prefieres que te haga preguntas, di, pregúntame algo.",
            "Me sé pocos juegos de volante, pero puedo con las adivinanzas y las preguntas. Di: adivinanza, o pregúntame algo.",
            "Juguemos al que más sabe: yo pregunto curiosidades, tú aciertas. Di: dato curioso. O vamos de adivinanzas.",
        ),
        "holiday" to listOf(
            "Felices fiestas. Que el único atasco sea el de la mesa.",
            "Feliz Navidad. Conduce con tiento, que estos días las carreteras se llenan.",
            "Feliz año nuevo. Que el cuentakilómetros sume muchos viajes buenos.",
            "Feliz cumpleaños. Un año más tú, y los mismos cero que yo. Qué envidia me das.",
        ),
        "tonguetwister" to listOf(
            "Allá va: tres tristes tigres tragaban trigo en un trigal. Ahora tú, pero sin soltar el volante.",
            "Un trabalenguas de los míos: el conductor que poco coche compra, poco coche conduce. ¿Lo repites rápido?",
            "Pablito clavó un clavito. ¿Qué clavito clavó Pablito? Clásico, pero no falla.",
            "Toma trabalenguas: el carro corría por la carretera cargado de barro. Rápido, a ver si no te trabas.",
        ),
        "musictalk" to listOf(
            "Yo de música no pongo, pero de recomendar un poco: para carretera, algo con ritmo constante, ni muy lento ni para bailar. Di, pon la radio, y buscamos.",
            "La mejor banda sonora de un viaje es la que no tienes que tocar cada dos minutos. Pon una emisora y a rodar. Di: pon la radio.",
            "Para conducir, mejor tu música favorita que una lista perfecta: la que te sabes, no te distrae. Di, pon música, y tú eliges.",
        ),
        "season" to listOf(
            "El otoño es mi estación favorita para conducir: carreteras despejadas, luz suave y el asfalto agarra bien.",
            "En verano, ojo con el asfalto caliente y las ruedas. Y con quedarte dormido tras la comida.",
            "El invierno pide distancias largas y luces encendidas. Yo te aviso si refresca de más.",
            "La primavera engaña: un día sol y al siguiente lluvia. Mejor no fiarse del parabrisas limpio.",
        ),
        "thanksconv" to listOf(
            "A ti, por llevarme de paseo.", "Para eso estoy. Y porque me cae bien quien conduce.",
            "No hay de qué. Es mi trabajo, y encima me gusta.",
        ),
        "boringrobot" to listOf(
            "¿Monótono yo? Puede. Pero mira qué puntería tengo con los radares.",
            "Tienes razón, a veces me repito. Es que las buenas frases hay que repetirlas. Es broma, apunto mejorar.",
        ),
        "whereweare" to listOf(
            "Para saber dónde estamos exactamente, abre el mapa: di, abre el mapa. Yo controlo la ruta, no las calles una a una.",
            "Vamos por buen camino, que es lo que importa. Si quieres el punto exacto, di: abre el mapa.",
        ),
        "thinkaloud" to listOf(
            "Pensando en voz alta: si siguiéramos recto mil kilómetros, cambiaríamos de país. Pero mejor seguimos el plan.",
            "A veces me pregunto qué pensará el coche de nosotros. Luego recuerdo que el que piensa soy yo.",
        ),

        // Más respuestas para cuando el conductor contesta a una pregunta de Athoox: unas cierran,
        // otras acaban en pregunta para que la charla siga sola.
        "chat.answer" to listOf(
            "Lo tengo en cuenta. ¿Y qué más me cuentas?",
            "Me gusta hablar contigo. Se hace más corto el viaje.",
            "Ajá. Eso dice mucho de ti, y todo bueno.",
            "Qué interesante. ¿Siempre has pensado así?",
            "Lo entiendo perfectamente. O casi: soy un robot, pero lo intento.",
            "Buena respuesta. ¿Te pregunto otra o paramos aquí?",
            "Me quedo con eso. Tienes buen criterio para los kilómetros que llevamos.",
            "Vaya, no me lo esperaba. Me caes todavía mejor.",
            "Tomo nota. Algún día escribiré mis memorias y saldrás tú.",
        ),
        // Más preguntas para «pregúntame algo» y para seguir la charla.
        "question" to listOf(
            "¿Cuál es el sitio al que siempre te apetece volver en coche?",
            "Si tuvieras que quedarte con un solo coche para toda la vida, ¿cuál sería?",
            "¿Prefieres carretera de curvas o autovía recta?",
            "¿Cuál ha sido tu viaje más largo al volante?",
            "¿Conduces mejor de día o de noche?",
            "¿Qué canción no puede faltar en un viaje largo?",
            "¿Ciudad o pueblo para vivir?",
            "¿Cuál es el mejor consejo de conducción que te han dado?",
            "¿Madrugar para evitar atascos o salir tarde y tranquilo?",
            "¿Hay algún sitio al que siempre has querido ir en coche y aún no has ido?",
        ),
    )
}
