package com.cockpitf30.assistant

/**
 * 1.0.112: más frases donde se notaba la repetición: las del copiloto, las coletillas tras abrir algo,
 * la charla corta y los acompañantes. Se suman a las de siempre; [RecentLines] evita repetir. Sin género
 * en las que van a un acompañante (por el nombre no se sabe).
 */
internal object LinesPlus {
    /** Comentarios y preguntas del copiloto cuando no hay nada del viaje que contar. */
    val IDLE: List<CopilotLine> = listOf(
        "Llevo un rato contando coches blancos. Voy perdiendo la cuenta, pero con dignidad.",
        "¿Sabes qué me gusta de viajar contigo? Que nunca me pides que conduzca yo.",
        "Si fueras una canción ahora mismo, ¿cuál serías?",
        "Estoy pensando en aprender a silbar. Avísame si es mala idea.",
        "¿Cuál es el sitio más bonito al que has llegado conduciendo?",
        "Un dato inútil: yo no tengo rodillas y aun así me canso de los baches.",
        "¿Eres más de mapa de papel o de que te lo diga yo?",
        "Todo en orden por aquí. Lo digo porque nadie lo pregunta nunca.",
        "¿Qué es lo primero que aprendiste a cocinar? Yo, nada. Pero soy buen público.",
        "Si pudieras tener cualquier coche por un día, ¿cuál elegirías? Piénsalo, que este nos está oyendo.",
        "He revisado mis circuitos y sigo siendo encantador.",
        "¿Cuándo fue la última vez que cogiste una carretera solo por gusto?",
        "Me han dicho que el silencio es oro. Yo estoy más cerca del cobre.",
        "¿Qué película verías hoy otra vez como si fuera la primera?",
        "Voy repasando las señales de tráfico. La de ceda el paso me parece la más educada.",
        "¿Playa, montaña o sofá? Sin presión, pero te estoy evaluando.",
        "A veces sueño con una autopista recta, vacía y con buena cobertura.",
        "¿Cuál fue tu primer coche? Los primeros coches nunca se olvidan. Ni sus averías.",
        "El motor suena contento. O eso quiero creer.",
        "¿Qué comida te recuerda a tu infancia?",
        "Si los semáforos tuvieran nombre, el último se llamaría Paciencia.",
        "¿Madrugar o trasnochar? Yo hago las dos cosas, pero no presumo.",
        "Estoy considerando escribir mis memorias. Primer capítulo: baches que he conocido.",
        "¿Qué consejo le darías a tu yo de dieciocho años? Aparte de comprar criptomonedas.",
        "Vamos bien. Lo apunto en el diario de a bordo: hoy, sin novedad.",
        "¿Cuál es la mejor gasolinera en la que has tomado café? Esas cosas hay que compartirlas.",
        "Si este coche hablara, seguro que te daba la razón. Yo, depende.",
        "¿Hay algún pueblo al que siempre dices que vas a parar y nunca paras?",
        "Me gusta el ruido de la carretera. Es como música, pero sin estribillo.",
        "¿A quién llevarías en un viaje de mil kilómetros? Yo ya cuento como equipaje.",
        "He estado practicando mi voz seria. Era esta.",
        "¿Qué es lo que más te relaja al volante?",
        "Hoy he aprendido que los túneles también tienen eco digital. Interesante, ¿verdad? Bueno, un poco.",
        "¿Cuál es tu palabra favorita? La mía es llegada.",
        "Si te sirve de algo, creo que hoy conduces mejor que ayer.",
        "¿Qué harías con una tarde libre y el depósito lleno?",
        "Prometí no hablar por hablar. Se me da fatal cumplir esa promesa.",
        "¿Qué superpoder elegirías? Encontrar aparcamiento también cuenta.",
        "Las nubes de hoy merecen un aplauso. Las manos, en el volante.",
        "¿Cuál ha sido la mejor decisión que has tomado este año?",
    ).mapIndexed { i, t -> CopilotLine("idle.plus$i", t) }

    /** Coletillas tras cada respuesta, por tipo. */
    val QUIPS: Map<String, List<String>> = mapOf(
        "open.fuel" to listOf("Que no se diga que no compara uno.", "La manguera verde no, por favor.", "A ver quién gana hoy la subasta.", "Pide el ticket. Nunca se sabe."),
        "open.vehicle" to listOf("Te dejo en buenas manos alemanas.", "Si te pregunta por mí, dile que estoy ocupado.", "Cinco minutos, ¿eh?"),
        "open.trip" to listOf("Los deberes, hechos.", "Esto lo firma cualquier notario.", "Aquí no se redondea a favor de nadie."),
        "open.weather" to listOf("Yo solo lo cuento, no lo fabrico.", "Si sale sol, me pongo las gafas. Figuradas.", "Mira por la ventanilla y comparamos.", "El paraguas, en el maletero. Siempre en el maletero."),
        "open.phone" to listOf("Sé breve, que luego me pongo celoso.", "Saluda de mi parte.", "Si es tu madre, dile que conduces bien."),
        "open.apps" to listOf("Elige, pero vuelve.", "Más aplicaciones que botones tenía un avión antiguo.", "Yo ya he elegido: me quedo aquí."),
        "open.settings" to listOf("Toca con cariño.", "Si algo suena raro después, has sido tú.", "Aquí es donde se decide todo."),
        "open.home" to listOf("Como en casa, en ningún sitio.", "De vuelta al puente de mando.", "Hogar, dulce cuadro."),
        "open.route" to listOf("Ojo avizor.", "Los radares no descansan. Nosotros tampoco.", "Todo lo que viene, a la vista."),
        "open.performance" to listOf("Los números, para el circuito.", "Mira, pero no te emociones.", "Aquí es donde el motor presume."),
        "nav" to listOf("Maps pone el camino y yo la conversación.", "Cinturones y buena música.", "Si hay atasco, la culpa es de los demás.", "Me apunto. Como si tuviera elección.", "Allá vamos. Literalmente.", "Que el camino sea corto y el aparcamiento fácil."),
        "music" to listOf("Sube el volumen, que yo aguanto.", "Prometo seguir el ritmo con los intermitentes.", "Elige algo que conozcamos los dos.", "Si es bueno, no digo nada. Si es malo, tampoco."),
        "maps" to listOf("Norte arriba, como Dios manda.", "El mundo, en una pantalla.", "Si te pierdes, seremos dos."),
        "mode.sport" to listOf("El rojo te sienta bien.", "Respira hondo y mira lejos.", "Mi pulso también ha subido, si lo tuviera."),
        "mode.night" to listOf("Luces bajas y voz suave.", "La noche es nuestra. Con prudencia.", "Ámbar, como las farolas buenas."),
        "mode.normal" to listOf("Vuelta a la calma.", "Ni mucho ni poco: perfecto.", "Modo persona sensata, activado."),
        "weather" to listOf("Mañana te cuento si he acertado.", "El cielo tiene la última palabra."),
        "trip" to listOf("Y los que nos quedan.", "Cuentas claras.", "Lo llevo al día."),
        "time" to listOf("Ni un minuto más, ni uno menos.", "El tiempo vuela. Nosotros, no.", "Buena hora para estar en marcha."),
        "speed" to listOf("Lo digo sin segundas.", "El cuentakilómetros y yo estamos de acuerdo."),
        "range" to listOf("Échale cuentas.", "De momento, sin dramas.", "Yo no me quedo tirado, te lo aviso."),
        "copilot" to listOf("Lo digo con cariño.", "Fin del comunicado.", "Sigo atento.", "Eso es todo, de momento.", "Vuelvo a lo mío."),
    )

    /** Coletilla que vale detrás de casi todo. */
    val GENERIC: List<String> = listOf(
        "Así da gusto.", "Un placer, como casi siempre.", "Apuntado queda.", "A mandar, que para eso estoy.", "Sin despeinarme.",
        "Ni tan mal, ¿no?", "Otro éxito para la saca.", "Y sin leer las instrucciones.", "Lo tenía en la punta del procesador.",
        "Me ha salido bordado.", "Servicio de guante blanco.", "Más rápido que un semáforo en verde.", "Lo he hecho con una mano. Metafórica.",
        "Si hay propina, en voltios.", "Trabajo en equipo: tú hablas y yo acierto.",
    )

    val HOME: List<String> = listOf(
        "Ya huele a casa. O eso supongo.", "Fin de etapa. Estamos en casa.", "Motor a descansar, que ya estamos en casa.",
        "Casa. Aparca con calma, que nadie nos espera con cronómetro.", "Otra vez en casa y sin un rasguño.", "En casa. Las llaves, en su sitio de siempre.",
        "Llegamos a casa. Mañana, más y mejor.", "Ya estamos en casa. Ha sido un placer, {name}.",
    )

    val UNKNOWN_SHORT: List<String> = listOf(
        "Se me ha escapado. ¿Otra vez?", "Eso no lo he pillado. ¿Me lo dices de otra forma?", "Con el ruido no te he oído. ¿Repites?",
        "Casi. ¿Me lo repites más despacio?", "¿Cómo has dicho?", "Perdona, estaba mirando la carretera. ¿Qué decías?",
    )

    /** Charla: se suma a lo que ya hay de cada tema. */
    val CHAT: Map<String, List<String>> = mapOf(
        "howareyou" to listOf(
            "De maravilla. Con batería, cobertura y buena compañía.", "Muy bien. Hoy no me ha fallado ni un sensor. ¿Y tú?",
            "En plena forma. He dormido con el contacto quitado.", "Bien, gracias por preguntar. Casi nadie pregunta. ¿Tú qué tal?",
            "Como un motor recién revisado. ¿Y tú, cómo vas?",
        ),
        "chat.answer" to listOf(
            "Me lo apunto. Dice mucho de ti.", "Interesante. No me lo esperaba.", "Buena respuesta. Yo habría dicho algo parecido, con más cables.",
            "Vaya. Cuéntame más cuando quieras.", "Te entiendo. Bueno, lo intento.", "Eso me lo guardo para el próximo viaje.",
            "Me gusta cómo piensas.", "Ahí tienes razón.", "Mira, eso no me lo había dicho nadie.", "Tomo nota mental. De las de silicio.",
        ),
        "question" to listOf(
            "¿Qué tres cosas te llevarías a una isla desierta? El coche no cabe.", "¿Cuál es el mejor consejo que te han dado?",
            "Si mañana pudieras amanecer en cualquier ciudad, ¿en cuál sería?", "¿Qué canción te sabes entera, pero entera de verdad?",
            "¿Qué trabajo querías tener cuando eras pequeño?", "¿Cuál es tu plato estrella en la cocina?", "¿Qué libro o película le recomendarías a un robot?",
            "¿Qué se te da sorprendentemente bien?", "¿Cuál es el viaje que tienes pendiente?", "¿Qué te hizo reír por última vez de verdad?",
            "¿Con qué personaje histórico cenarías?", "¿Qué manía tienes que nadie entiende?",
        ),
        "thanksconv" to listOf("A ti, por la compañía.", "No hay de qué. Va incluido en el precio.", "Gracias a ti por hablarme. Hay quien solo me grita."),
        "cheer" to listOf(
            "Hoy lo estás haciendo mejor de lo que crees.", "Cualquiera puede conducir. Hacerlo con calma es otro nivel, y tú lo tienes.",
            "Hay días cuesta arriba. Para eso están las marchas cortas.", "Si hoy solo avanzas un poco, también cuenta.",
        ),
        "advice" to listOf(
            "Mira lejos: donde van los ojos va el coche.", "En lluvia, el doble de distancia. Y luego un poco más.",
            "Si te pones nervioso, suelta aire despacio. Funciona hasta en los atascos.", "Antes de un viaje largo, presión de los neumáticos. Cinco minutos bien gastados.",
            "Deja siempre una salida: un hueco a un lado por si el de delante frena.",
        ),
        "day" to listOf("Mi día va sobre ruedas. Perdón, tenía que decirlo.", "De momento, redondo. ¿Y el tuyo?", "Tranquilo. Un par de baches y mucha conversación."),
        "whatdoing" to listOf("Hacer guardia, que alguien tiene que hacerla.", "Sumar kilómetros de cabeza. Soy así de divertido.", "Estar pendiente de ti y de los radares. Por ese orden."),
        "talkative" to listOf(
            "Venga, charlemos. ¿Qué tal te ha ido la semana?", "Con mucho gusto. Empiezo yo: ¿café solo o con leche?",
            "Perfecto, que me estaba aburriendo. ¿De qué hablamos, de coches o de la vida?", "Aquí me tienes. ¿Qué es lo mejor que te ha pasado hoy?",
        ),
        "longtrip" to listOf("Cada kilómetro que pasa ya no vuelve a molestar.", "Los viajes largos se comen a bocados: hasta la próxima salida y ya veremos.", "Falta menos que antes. Matemática pura."),
        "weather.chat" to listOf("Tenemos climatizador, así que ganamos nosotros.", "El tiempo hace lo que quiere. Le tengo cierta envidia.", "Días así son los que justifican un buen coche."),
    )

    // ---------------------------------------------------------------- acompañantes ({p} = quien va, {d} = quien conduce)

    val PASSENGER_HELLO = listOf(
        "Hola, {p}. Soy Athoox. Encantado de tener público nuevo.",
        "¡{p} a bordo! Soy Athoox. Aquí el aire acondicionado lo negocia cada cual.",
        "Hola, {p}. Soy Athoox. Asiento, cinturón y buena conversación: no hace falta más.",
        "Qué alegría, {p}. Soy Athoox. Si te aburres, di: vamos a jugar.",
        "Hola, {p}. Soy Athoox. Norma de la casa: quien va al lado elige la música. Ya lo arreglaremos.",
    )
    val PASSENGER_TALK = listOf(
        "{p}, ¿qué es lo más raro que has visto por la ventanilla en un viaje?",
        "{p}, si este viaje fuera una película, ¿de qué género sería?",
        "{p}, ¿eres de llevar la maleta hecha con días de antelación o cinco minutos antes?",
        "{p}, ¿a qué sitio volverías mañana mismo?",
        "{p}, confiesa: ¿alguna vez has fingido dormir en un coche?",
        "{p}, ¿cuál es tu comida de área de servicio favorita?",
        "{p}, si tuvieras que ponerme otro nombre, ¿cuál sería?",
        "{p}, ¿dulce o salado para el camino?",
        "{p}, ¿qué tres canciones pondrías ahora mismo?",
        "{p}, ¿ventanilla abierta o climatizador? Es una pregunta delicada, lo sé.",
        "{p}, ¿cuál fue tu primer viaje largo en coche?",
        "{p}, ¿qué idioma te gustaría hablar sin estudiar?",
        "{p}, ¿qué te llevarías a la Luna, además de un buen abrigo?",
        "{p}, ¿cuál es el mejor plan para un domingo de lluvia?",
        "{p}, ¿cuál es tu superpoder cotidiano? El mío es avisar de los radares.",
        "{p}, ¿prefieres saber cuánto falta o que sea una sorpresa?",
        "{p}, ¿qué serie recomendarías sin dudar?",
        "{p}, ¿quién conduce mejor de tu familia? No saldrá de este coche.",
        "{p}, ¿qué olor te recuerda a las vacaciones?",
        "{p}, si ganáramos hoy la lotería, ¿cuál sería la primera parada?",
        "{p}, ¿alguna vez has hecho autostop?",
        "{p}, ¿qué te gustaba más de los viajes cuando eras pequeño?",
    )
    val PASSENGER_ERRANDS = listOf(
        "{p}, te nombro vigía oficial. Si ves una cigüeña, me avisas.",
        "{p}, si quieres un reto, di: vamos a jugar. Llevo el marcador sin hacer trampas.",
        "{p}, ¿repartes tú el agua? Yo no tengo manos y aquí hay que hidratarse.",
        "{p}, pregúntame lo que quieras: un pueblo, un personaje, una curiosidad. Para eso estoy.",
        "{p}, si alguien bosteza, cuéntale algo. Es una orden médica. Más o menos.",
        "{p}, cuando quieras saber cuánto falta, pregúntame. Yo no me canso de contestar.",
        "{p}, te dejo elegir el tema de conversación. Sin política, que hay curvas.",
    )
    val PASSENGER_BYE = listOf(
        "Que te vaya muy bien, {p}. Se te echará de menos en el asiento.",
        "{p}, fin de trayecto para ti. Gracias por la charla.",
        "Hasta pronto, {p}. Cuidado al abrir la puerta.",
        "Adiós, {p}. Te guardo el sitio.",
    )
    val PASSENGER_ARRIVED = listOf(
        "{p}, misión cumplida: hemos llegado.",
        "Fin del viaje, {p}. Cinco estrellas para ti como acompañante.",
        "Aquí es, {p}. Estira las piernas, que te lo has ganado.",
    )
    /** Al parar el motor, sin saber si se bajan o es un descanso. */
    val PASSENGER_STOP = listOf(
        "{p}, si te bajas aquí, ha sido un placer. Y si es solo una parada, aquí te espero.",
        "Parada, {p}. Si es la tuya, hasta la próxima. Si no, no tardes, que esto sin ti no es lo mismo.",
        "{p}, gracias por la compañía. Si luego seguimos, continuamos la charla.",
    )
    val PASSENGER_STOP_MANY = listOf(
        "{p}, si os bajáis aquí, ha sido un placer. Y si es solo una parada, aquí os espero.",
        "Parada. {p}, si es la vuestra, hasta la próxima. No os dejéis nada.",
        "{p}, gracias por la compañía. Si luego seguimos, continuamos la charla.",
    )
    val STILL_HERE = listOf(
        "{d}, conmigo puedes contar también a la vuelta.", "{d}, yo me quedo vigilando el fuerte.", "{d}, aquí sigo, como siempre. No tengo otro plan.",
        "Y {d}, gracias por conducir. Alguien tenía que hacerlo.", "{d}, descansa un poco. Yo me quedo de guardia.",
    )
}
