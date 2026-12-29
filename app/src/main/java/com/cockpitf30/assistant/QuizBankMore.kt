package com.cockpitf30.assistant

/**
 * Más preguntas del juego (1.0.112). Una por línea: pregunta|buena|mala|mala|nota (opcional). En texto y no
 * en código para que quepan cientos sin engordar la app. Solo datos que no cambian de un año a otro.
 */
internal object QuizBankMore {
    private const val GEO = """
¿Cuál es la capital de Portugal?|Lisboa|Oporto|Coímbra
¿Cuál es la capital de Marruecos?|Rabat|Casablanca|Marrakech
¿Cuál es la capital de Suiza?|Berna|Zúrich|Ginebra
¿Cuál es la capital de Nueva Zelanda?|Wellington|Auckland|Christchurch
¿Cuál es la capital de Argentina?|Buenos Aires|Rosario|Mendoza
¿Cuál es la capital de Colombia?|Bogotá|Medellín|Cartagena
¿Cuál es la capital de Perú?|Lima|Cuzco|Arequipa
¿Cuál es la capital de Chile?|Santiago|Valparaíso|Concepción
¿Cuál es la capital de Cuba?|La Habana|Varadero|Trinidad
¿Cuál es la capital de Polonia?|Varsovia|Cracovia|Praga
¿Cuál es la capital de Hungría?|Budapest|Bucarest|Viena
¿Cuál es la capital de Rumanía?|Bucarest|Budapest|Sofía
¿Cuál es la capital de Croacia?|Zagreb|Split|Belgrado
¿Cuál es la capital de Finlandia?|Helsinki|Estocolmo|Tallin
¿Cuál es la capital de Dinamarca?|Copenhague|Oslo|Estocolmo
¿Cuál es la capital de Islandia?|Reikiavik|Oslo|Dublín
¿Cuál es la capital de Irlanda?|Dublín|Belfast|Cork
¿Cuál es la capital de Escocia?|Edimburgo|Glasgow|Aberdeen
¿Cuál es la capital de Egipto?|El Cairo|Alejandría|Luxor
¿Cuál es la capital de Kenia?|Nairobi|Mombasa|Kampala
¿Cuál es la capital de la India?|Nueva Delhi|Bombay|Calcuta
¿Cuál es la capital de China?|Pekín|Shanghái|Hong Kong
¿Cuál es la capital de Vietnam?|Hanói|Saigón|Bangkok
¿Cuál es la capital de Tailandia?|Bangkok|Phuket|Manila
¿Cuál es la capital de Filipinas?|Manila|Cebú|Yakarta
¿Cuál es la capital de Bélgica?|Bruselas|Brujas|Amberes
¿Cuál es la capital de Austria?|Viena|Salzburgo|Múnich
¿Cuál es la capital de Uruguay?|Montevideo|Asunción|Punta del Este
¿Cuál es la capital de Paraguay?|Asunción|Montevideo|Sucre
¿Cuál es la capital de Venezuela?|Caracas|Maracaibo|Valencia
¿Cuál es la capital de Ecuador?|Quito|Guayaquil|Cuenca
¿Cuál es la capital de Estados Unidos?|Washington|Nueva York|Los Ángeles
¿Cuál es la capital de Extremadura?|Mérida|Cáceres|Badajoz
¿Cuál es la capital de Galicia?|Santiago de Compostela|La Coruña|Vigo
¿En qué provincia está Ronda?|Málaga|Cádiz|Sevilla
¿En qué provincia está Benidorm?|Alicante|Valencia|Castellón
¿En qué provincia está Cadaqués?|Gerona|Barcelona|Tarragona
¿En qué provincia está Úbeda?|Jaén|Granada|Córdoba
¿En qué provincia está Trujillo?|Cáceres|Badajoz|Toledo
¿En qué provincia está Peñíscola?|Castellón|Tarragona|Alicante
¿En qué provincia está Jerez de la Frontera?|Cádiz|Huelva|Sevilla
¿En qué comunidad está Llanes?|Asturias|Cantabria|Galicia
¿En qué ciudad está el museo Guggenheim español?|Bilbao|San Sebastián|Vitoria
¿En qué ciudad está la playa de La Concha?|San Sebastián|Santander|Gijón
¿En qué ciudad está la Ciudad de las Artes y las Ciencias?|Valencia|Barcelona|Zaragoza
¿En qué ciudad está la Giralda?|Sevilla|Córdoba|Málaga
¿En qué ciudad está la basílica del Pilar?|Zaragoza|Huesca|Logroño
¿En qué ciudad están las casas colgadas?|Cuenca|Toledo|Segovia
¿En qué ciudad está la torre de Hércules?|La Coruña|Cádiz|Gijón
¿En qué ciudad está la mezquita convertida en catedral?|Córdoba|Granada|Toledo
¿Qué río pasa por Zaragoza?|Ebro|Duero|Júcar
¿Qué río pasa por Valladolid?|Pisuerga|Tajo|Miño
¿Qué río pasa por Toledo?|Tajo|Duero|Segura
¿Qué río pasa por Mérida?|Guadiana|Guadalquivir|Tajo
¿Qué río pasa por París?|Sena|Ródano|Támesis
¿Qué río pasa por Roma?|Tíber|Ródano|Arno
¿Qué río pasa por Budapest?|Danubio|Rin|Elba
¿Qué río pasa por El Cairo?|Nilo|Níger|Congo
¿En qué mar desemboca el Ebro?|Mediterráneo|Cantábrico|Adriático
¿Dónde desemboca el Guadalquivir?|Sanlúcar de Barrameda|Ayamonte|Almería
¿Qué estrecho separa España de Marruecos?|Gibraltar|Magallanes|Bering
¿Qué cordillera separa España de Francia?|Los Pirineos|Los Alpes|Los Cárpatos
¿Qué cordillera recorre Sudamérica de norte a sur?|Los Andes|Las Rocosas|El Himalaya
¿En qué cordillera está el Everest?|Himalaya|Andes|Alpes
¿Cuál es la montaña más alta de África?|Kilimanjaro|Teide|Monte Kenia
¿En qué país está el Kilimanjaro?|Tanzania|Nigeria|Etiopía
¿Cuál es la isla más grande del mundo?|Groenlandia|Madagascar|Borneo|Australia se cuenta como continente.
¿Cuál es la isla más grande de las Canarias?|Tenerife|Fuerteventura|Gran Canaria
¿Cuál es la isla más grande de las Baleares?|Mallorca|Menorca|Ibiza
¿En qué isla está el parque de Timanfaya?|Lanzarote|Tenerife|La Palma
¿En qué isla está el Roque Nublo?|Gran Canaria|La Gomera|El Hierro
¿A qué país pertenece Sicilia?|Italia|Grecia|Malta
¿A qué país pertenece la isla de Creta?|Grecia|Turquía|Italia
¿A qué país pertenece Hawái?|Estados Unidos|Japón|Filipinas
¿A qué país pertenece la isla de Pascua?|Chile|Perú|Ecuador
¿A qué país pertenecen las islas Galápagos?|Ecuador|Colombia|Perú
¿En qué país están las pirámides de Guiza?|Egipto|Sudán|México
¿En qué país está Petra?|Jordania|Israel|Líbano
¿En qué país está el Taj Mahal?|India|Pakistán|Nepal
¿En qué país están los templos de Angkor?|Camboya|Vietnam|Birmania
¿En qué país está Chichén Itzá?|México|Guatemala|Honduras
¿En qué país está Stonehenge?|Inglaterra|Irlanda|Francia
¿En qué país está Transilvania, la tierra de Drácula?|Rumanía|Bulgaria|Hungría
¿En qué país está la ciudad de Dubrovnik?|Croacia|Grecia|Italia
¿En qué país está la ciudad de Cracovia?|Polonia|Alemania|Ucrania
¿En qué país está la ciudad de Casablanca?|Marruecos|Argelia|Túnez
¿En qué país está la ciudad de Marsella?|Francia|Italia|Bélgica
¿En qué país está la ciudad de Osaka?|Japón|China|Corea del Sur
¿Entre qué dos países están las cataratas de Iguazú?|Argentina y Brasil|Chile y Perú|Colombia y Venezuela
¿Qué dos mares une el canal de Suez?|Mediterráneo y Rojo|Negro y Caspio|Báltico y Norte
¿En qué país está el canal que une el Atlántico y el Pacífico?|Panamá|Nicaragua|Costa Rica
¿Cuál es el país más pequeño del mundo?|Ciudad del Vaticano|Mónaco|San Marino
¿Cuál es el río más caudaloso del mundo?|Amazonas|Nilo|Misisipi
¿Qué gran lago comparten Perú y Bolivia?|Titicaca|Maracaibo|Victoria
¿Cuál es el lago más profundo del mundo?|Baikal|Victoria|Superior
¿Qué país es muy largo y estrecho, junto al Pacífico?|Chile|Uruguay|Bolivia
¿Qué país tiene una hoja de arce en la bandera?|Canadá|Japón|Líbano
¿Qué país tiene un círculo rojo sobre fondo blanco en la bandera?|Japón|China|Turquía
¿De qué país es la bandera azul con una cruz amarilla?|Suecia|Finlandia|Noruega
¿De qué color es el fondo de la bandera de la Unión Europea?|Azul|Verde|Blanco
¿Cuántas estrellas tiene la bandera de la Unión Europea?|Doce|Quince|Veinte
¿Cuántas estrellas tiene la bandera de Estados Unidos?|50|48|52
¿En qué océano están las Maldivas?|Índico|Pacífico|Atlántico
¿En qué océano están las Azores?|Atlántico|Índico|Pacífico
¿Qué ciudad italiana tiene canales en lugar de calles?|Venecia|Nápoles|Turín
¿Qué ciudad es conocida como la Gran Manzana?|Nueva York|Chicago|Boston
¿Qué ciudad es conocida como la Ciudad Eterna?|Roma|Atenas|Jerusalén
¿Qué ciudad española es conocida como la Tacita de Plata?|Cádiz|Málaga|Huelva
¿En qué ciudad está el Coliseo?|Roma|Verona|Milán
¿En qué ciudad está el Partenón?|Atenas|Roma|Esparta
¿En qué ciudad está la Puerta de Brandeburgo?|Berlín|Viena|Hamburgo
¿En qué ciudad está la Sirenita?|Copenhague|Hamburgo|Ámsterdam
¿En qué ciudad está el puente Golden Gate?|San Francisco|Nueva York|Seattle
¿En qué ciudad está el Cristo Redentor?|Río de Janeiro|Lisboa|Buenos Aires
¿En qué ciudad está la Plaza Roja?|Moscú|Kiev|Minsk
¿En qué ciudad está la Casa Blanca?|Washington|Filadelfia|Nueva York
¿En qué ciudad está la torre de Belém?|Lisboa|Oporto|Sevilla
"""

    private const val HISTORY = """
¿En qué año empezó la Primera Guerra Mundial?|1914|1905|1939
¿En qué año terminó la Segunda Guerra Mundial?|1945|1939|1950
¿En qué año empezó la guerra civil española?|1936|1931|1923
¿En qué año terminó la guerra civil española?|1939|1936|1945
¿En qué año empezó la Revolución francesa?|1789|1812|1689
¿En qué año fueron los Juegos Olímpicos de Barcelona?|1992|1988|1996
¿En qué año fue la Expo de Sevilla?|1992|1982|2002
¿En qué siglo cayó el Imperio romano de Occidente?|Siglo quinto|Siglo décimo|Siglo octavo
¿Qué ciudad tomaron los griegos con un caballo de madera?|Troya|Atenas|Cartago
¿Qué general cruzó los Alpes con elefantes?|Aníbal|Julio César|Alejandro Magno
¿De qué ciudad era Aníbal?|Cartago|Roma|Atenas
¿Quién cruzó el Rubicón?|Julio César|Marco Antonio|Nerón
¿Qué emperador gobernaba Roma durante el gran incendio del año 64?|Nerón|Trajano|Augusto
¿Qué emperador romano nació en Itálica, junto a Sevilla?|Trajano|Nerón|Calígula
¿Quién fue la última reina del Egipto antiguo?|Cleopatra|Nefertiti|Hatshepsut
¿Qué reina apoyó el primer viaje de Colón?|Isabel la Católica|Juana la Loca|María Cristina
¿Cuál era una de las tres naves de Colón?|La Pinta|La Esperanza|La Victoria
¿De qué puerto salió Colón en su primer viaje?|Palos de la Frontera|Cádiz|Barcelona
¿Quién conquistó el Imperio azteca?|Hernán Cortés|Francisco Pizarro|Magallanes
¿Quién conquistó el Imperio inca?|Francisco Pizarro|Hernán Cortés|Américo Vespucio
¿Qué pueblo construyó Machu Picchu?|Los incas|Los mayas|Los aztecas
¿Cuál era la capital del Imperio azteca?|Tenochtitlan|Cuzco|Tikal
¿Quién fue derrotado en Waterloo?|Napoleón|Nelson|Bismarck
¿En qué isla murió Napoleón?|Santa Elena|Elba|Córcega
¿Cómo llamamos a la flota que Felipe Segundo envió contra Inglaterra?|La Armada Invencible|La Flota de Indias|La Santa Liga
¿Qué rey mandó construir El Escorial?|Felipe Segundo|Carlos Tercero|Alfonso Décimo
¿A qué rey llamaban el Sabio?|Alfonso Décimo|Pedro Primero|Sancho Cuarto
¿Cómo llamaban a Rodrigo Díaz de Vivar?|El Cid|El Greco|El Empecinado
¿En qué año tomaron Granada los Reyes Católicos?|1492|1212|1592
¿Qué guerra enfrentó al norte y al sur de Estados Unidos?|Guerra de Secesión|Guerra de Corea|Guerra de Vietnam
¿Qué presidente acabó con la esclavitud en Estados Unidos?|Abraham Lincoln|George Washington|Thomas Jefferson
¿Quién fue el primer presidente de Estados Unidos?|George Washington|Abraham Lincoln|John Adams
¿En qué ciudad asesinaron a Kennedy?|Dallas|Houston|Miami
¿Qué líder indio defendió la resistencia sin violencia?|Gandhi|Nehru|Buda
¿De qué país fue presidente Nelson Mandela?|Sudáfrica|Nigeria|Kenia
¿Quién fue la primera persona en viajar al espacio?|Yuri Gagarin|Neil Armstrong|John Glenn
¿Quién fue la primera mujer en viajar al espacio?|Valentina Tereshkova|Sally Ride|Amelia Earhart
¿Cómo se llamaba la perra que viajó al espacio en 1957?|Laika|Balto|Lassie
¿Qué misión llevó a personas a la Luna por primera vez?|Apolo once|Apolo trece|Géminis cuatro
¿Qué navegante dio nombre a América?|Américo Vespucio|Cristóbal Colón|Vasco da Gama
¿Quién llegó por mar a la India rodeando África?|Vasco da Gama|Marco Polo|Magallanes
¿De qué ciudad era Marco Polo?|Venecia|Roma|Nápoles
¿Qué ciudad japonesa sufrió la primera bomba atómica?|Hiroshima|Tokio|Kioto
¿Cómo se llamó el desembarco aliado de 1944 en Francia?|Normandía|Verdún|Dunkerque
¿Qué invento se asocia con Gutenberg?|La imprenta|El telescopio|La brújula
¿Qué pueblo inventó la pólvora?|Los chinos|Los romanos|Los griegos
¿Qué civilización escribía con jeroglíficos junto al Nilo?|Los egipcios|Los persas|Los fenicios
¿Qué piedra ayudó a descifrar los jeroglíficos?|La piedra Rosetta|La piedra filosofal|La piedra lunar
¿En qué ciudad estaba el faro que fue una de las siete maravillas?|Alejandría|Finisterre|Cartagena
¿Qué maravilla antigua sigue en pie?|La gran pirámide|El coloso de Rodas|Los jardines colgantes
¿Cómo se llamaban los guerreros del Japón feudal?|Samuráis|Vikingos|Espartanos
¿De dónde venían los vikingos?|Escandinavia|Mongolia|Persia
¿Qué conquistador mongol creó un imperio enorme?|Gengis Kan|Solimán|Saladino
¿Qué epidemia arrasó Europa en el siglo catorce?|La peste negra|El cólera|La viruela
¿Qué construyeron los chinos para defenderse por el norte?|La Gran Muralla|Un canal|Un foso
¿Qué emperador ordenó un muro en el norte de Britania?|Adriano|Calígula|Claudio
¿Qué se celebra en España el seis de diciembre?|La Constitución|La Hispanidad|El Trabajo
¿Qué día es la Fiesta Nacional de España?|Doce de octubre|Seis de diciembre|Primero de mayo
¿Qué motín de 1766 tuvo que ver con capas y sombreros?|Motín de Esquilache|Motín del té|Motín de Aranjuez
"""

    private const val SCIENCE = """
¿Qué planeta tiene los anillos más vistosos?|Saturno|Marte|Venus
¿A qué planeta llamamos el planeta rojo?|Marte|Júpiter|Mercurio
¿Cuál es el planeta más caliente del sistema solar?|Venus|Mercurio|Marte|Por su efecto invernadero.
¿Cuál es el planeta más alejado del Sol?|Neptuno|Saturno|Júpiter|Plutón ya no cuenta como planeta.
¿Cuántos planetas tiene el sistema solar?|Ocho|Nueve|Diez
¿Cómo se llama nuestra galaxia?|Vía Láctea|Andrómeda|Sombrero
¿Qué es el Sol?|Una estrella|Un planeta|Un cometa
¿Qué astro provoca sobre todo las mareas?|La Luna|Venus|Marte
¿Cuántos días tarda más o menos la Luna en dar la vuelta a la Tierra?|27|15|60
¿Cuántos minutos tiene un día?|1440|1200|2400
¿Qué cometa vuelve cada 76 años, más o menos?|Halley|Hale Bopp|Encke
¿Qué gas necesitamos respirar para vivir?|Oxígeno|Helio|Hidrógeno
¿Qué gas hace flotar los globos de feria?|Helio|Oxígeno|Nitrógeno
¿Cuál es el elemento más ligero?|Hidrógeno|Helio|Litio
¿Cuál es el elemento más abundante del universo?|Hidrógeno|Oxígeno|Hierro
¿De qué está hecho el diamante?|Carbono|Silicio|Calcio
¿Cuál de estos minerales es el más duro?|Diamante|Cuarzo|Talco
¿Cómo se llama la sal de mesa en química?|Cloruro de sodio|Bicarbonato|Sulfato de cobre
¿De qué dos elementos está hecha el agua?|Hidrógeno y oxígeno|Carbono y nitrógeno|Helio y cloro
¿A cuántos grados se congela el agua al nivel del mar?|Cero grados|Diez grados|Cien grados
¿Qué instrumento mide la temperatura?|Termómetro|Barómetro|Anemómetro
¿Qué instrumento mide la presión del aire?|Barómetro|Termómetro|Cronómetro
¿Qué instrumento mide la velocidad del viento?|Anemómetro|Barómetro|Altímetro
¿Qué mide un sismógrafo?|Los terremotos|Las tormentas|Las mareas
¿Qué mide la escala de Beaufort?|El viento|Los terremotos|El picante
¿Qué mide la escala Scoville?|El picante|El ruido|La dureza
¿En qué unidad se mide la corriente eléctrica?|Amperios|Litros|Grados
¿En qué unidad se mide la potencia?|Vatios|Metros|Grados
¿Qué viaja más rápido?|La luz|El sonido|Un cohete
¿Qué fuerza hace que las cosas caigan?|La gravedad|La inercia|El magnetismo
¿Qué científico se asocia con una manzana?|Newton|Darwin|Pasteur
¿Quién propuso la evolución por selección natural?|Darwin|Mendel|Newton
¿Quién descubrió la penicilina?|Fleming|Pasteur|Edison
¿Quién descubrió el radio y el polonio junto a su marido?|Marie Curie|Rosalind Franklin|Ada Lovelace
¿Quién defendió en el siglo dieciséis que la Tierra gira alrededor del Sol?|Copérnico|Ptolomeo|Aristóteles
¿Qué español ganó el Nobel por estudiar las neuronas?|Ramón y Cajal|Severo Ochoa|Isaac Peral
¿Quién inventó el autogiro?|Juan de la Cierva|Isaac Peral|Narciso Monturiol
¿Quiénes hicieron el primer vuelo con motor, en 1903?|Los hermanos Wright|Los hermanos Lumière|Los hermanos Montgolfier
¿Quién patentó el teléfono en 1876?|Graham Bell|Thomas Edison|Nikola Tesla
¿Qué parte del ojo tiene color?|El iris|La retina|La córnea
¿Qué órgano bombea la sangre?|El corazón|El hígado|El riñón
¿Qué órgano filtra la sangre y produce la orina?|El riñón|El pulmón|El estómago
¿Dónde está el hueso más pequeño del cuerpo?|En el oído|En la mano|En la nariz|Es el estribo.
¿Cuál es el hueso más largo del cuerpo?|Fémur|Húmero|Tibia
¿Cuántos dientes tiene un adulto con las muelas del juicio?|32|28|36
¿Cuántas vértebras cervicales tiene una persona?|Siete|Cinco|Doce
¿Cuántos pares de cromosomas tiene una persona?|23|21|46
¿Qué célula transporta el oxígeno en la sangre?|Glóbulo rojo|Plaqueta|Neurona
¿Cómo se llama el miedo a las arañas?|Aracnofobia|Claustrofobia|Acrofobia
¿Cómo se llama el miedo a los espacios cerrados?|Claustrofobia|Agorafobia|Hidrofobia
¿Cómo se alimentan las plantas con la luz?|Fotosíntesis|Digestión|Fermentación
¿Qué da el color verde a las plantas?|Clorofila|Melanina|Caroteno
¿Qué parte de la planta absorbe el agua del suelo?|La raíz|La flor|El fruto
¿Cómo se llama el paso de líquido a gas?|Evaporación|Fusión|Condensación
¿Cómo se llama el paso de sólido a líquido?|Fusión|Evaporación|Sublimación
¿Qué capa nos protege de los rayos ultravioleta?|Ozono|Argón|Vapor
¿Cómo se llama la roca fundida que sale de un volcán?|Lava|Arena|Granito
¿Qué roca volcánica flota en el agua?|Piedra pómez|Mármol|Pizarra
¿Cuántos grados suman los ángulos de un triángulo?|180|90|360
¿Cuántos grados tiene una vuelta completa?|360|180|400
¿Cuánto es siete por ocho?|56|54|63
¿Cuánto es nueve por nueve?|81|72|99
¿Cuántas caras tiene un cubo?|Seis|Ocho|Cuatro
¿Cuántas aristas tiene un cubo?|Doce|Ocho|Seis
¿Cuántos gramos tiene un kilo?|1000|100|500
¿Cuántos ceros tiene un millón?|Seis|Siete|Nueve
¿Cuántos bits tiene un byte?|Ocho|Diez|Dieciséis
"""

    private const val ANIMALS = """
¿Cuál es el animal más alto?|Jirafa|Elefante|Avestruz
¿Cuál es el ave más grande?|Avestruz|Cóndor|Águila
¿Cuál es el animal terrestre más grande?|Elefante africano|Rinoceronte|Hipopótamo
¿Cuál es el felino más grande?|Tigre|León|Jaguar
¿Cuál es el ave más rápida en picado?|Halcón peregrino|Golondrina|Búho
¿Qué animal tiene trompa?|Elefante|Jirafa|Camello
¿Qué animal tiene dos jorobas?|Camello|Dromedario|Llama
¿Qué animal tiene una sola joroba?|Dromedario|Camello|Alpaca
¿Qué animal es famoso por cambiar de color?|Camaleón|Tortuga|Erizo
¿Qué animal construye presas en los ríos?|Castor|Nutria|Topo
¿Qué animal produce miel?|Abeja|Hormiga|Mariposa
¿Qué animal se cría para hacer seda?|Gusano|Araña|Escarabajo
¿En qué se convierte una oruga?|Mariposa|Libélula|Saltamontes
¿En qué se convierte un renacuajo?|Rana|Pez|Lagartija
¿Cómo se llama la cría de la vaca?|Ternero|Potro|Cordero
¿Cómo se llama la cría del caballo?|Potro|Ternero|Cabrito
¿Cómo se llama la cría de la oveja?|Cordero|Lechón|Potro
¿Cómo se llama la cría del cerdo?|Lechón|Cabrito|Ternero
¿Cómo se llama la cría de la ballena?|Ballenato|Lobezno|Alevín
¿Cómo se llama la cría del lobo?|Lobezno|Osezno|Pollino
¿Cómo se llama la casa de las abejas?|Colmena|Madriguera|Nido
¿Cómo se llama un grupo de lobos?|Manada|Enjambre|Banco
¿Cómo se llama un grupo de peces?|Banco|Rebaño|Jauría
¿Cómo se llama un grupo de abejas?|Enjambre|Rebaño|Piara
¿Cómo se llama un grupo de ovejas?|Rebaño|Bandada|Enjambre
¿Qué sonido hace el caballo?|Relincha|Muge|Cacarea
¿Qué sonido hace la oveja?|Bala|Relincha|Ruge
¿Qué sonido hace la rana?|Croa|Maúlla|Muge
¿Qué sonido hace el lobo?|Aúlla|Cacarea|Muge
¿Cuántas patas tiene un insecto?|Seis|Ocho|Diez
¿Cuántos brazos tiene un pulpo?|Ocho|Seis|Diez
¿Qué es el delfín?|Mamífero|Pez|Reptil
¿Qué es la ballena?|Mamífero|Pez|Anfibio
¿Qué es la tortuga?|Reptil|Anfibio|Mamífero
¿Qué es la rana?|Anfibio|Reptil|Pez
¿Qué mamífero pone huevos?|Ornitorrinco|Murciélago|Delfín
¿Qué ave no vuela y vive en la Antártida?|Pingüino|Gaviota|Albatros
¿Qué ave caza de noche?|Búho|Gallina|Paloma
¿Qué ave hace nidos enormes en los campanarios?|Cigüeña|Golondrina|Cuervo
¿Qué ave repite palabras humanas?|Loro|Pato|Buitre
¿Qué ave tiene el plumaje rosa por lo que come?|Flamenco|Garza|Cisne
¿De dónde es originario el canguro?|Australia|Sudáfrica|Brasil
¿De dónde es originario el koala?|Australia|China|India
¿Qué come el koala?|Eucalipto|Bambú|Pescado
¿Dónde lleva el canguro a su cría?|En una bolsa|En la espalda|En la boca
¿Qué felino ibérico estuvo a punto de extinguirse?|Lince|Tigre|Guepardo
¿En qué polo viven los osos polares?|Polo Norte|Polo Sur|En ninguno
¿Cuál es el tiburón más grande?|Tiburón ballena|Tiburón blanco|Tiburón martillo
¿Qué pez remonta los ríos para desovar?|Salmón|Sardina|Merluza
¿Qué animal lleva su casa a cuestas?|Caracol|Conejo|Ratón
¿Qué animal suelta la cola para escapar?|Lagartija|Culebra|Sapo
¿Qué animales enormes se extinguieron hace 66 millones de años?|Los dinosaurios|Los mamuts|Los cocodrilos
¿Qué dinosaurio tenía tres cuernos?|Triceratops|Velociraptor|Diplodocus
¿Cuál es el macho de la oveja?|Carnero|Buey|Gallo
¿Cuál es la hembra del caballo?|Yegua|Cabra|Cierva
¿Qué animal sale del cruce de burro y yegua?|Mulo|Cebra|Poni
¿Qué animal muy lento vive en los árboles?|Perezoso|Mono|Ardilla
¿Qué animal se hace una bola llena de púas?|Erizo|Topo|Tejón
¿Qué raza de perro es famosa por sus rescates en los Alpes?|San Bernardo|Caniche|Galgo
¿Qué árbol da bellotas?|Encina|Pino|Olivo
¿Qué árbol da piñones?|Pino|Olmo|Roble
¿Qué árbol da aceitunas?|Olivo|Almendro|Castaño
¿Qué árbol sale en la bandera del Líbano?|Cedro|Palmera|Roble
¿Qué planta almacena agua en el desierto?|Cactus|Helecho|Trébol
¿Qué flor sigue al sol cuando es joven?|Girasol|Rosa|Tulipán
¿Qué país es famoso por sus tulipanes?|Países Bajos|Portugal|Irlanda
"""

    private const val CULTURE = """
¿Quién pintó La Gioconda?|Leonardo da Vinci|Miguel Ángel|Rafael
¿Quién pintó La noche estrellada?|Van Gogh|Monet|Cézanne
¿Quién pintó los relojes blandos?|Dalí|Picasso|Goya
¿Quién pintó Los fusilamientos del tres de mayo?|Goya|Velázquez|Sorolla
¿Quién pintó la bóveda de la Capilla Sixtina?|Miguel Ángel|Leonardo da Vinci|Botticelli
¿Quién pintó El grito?|Munch|Klimt|Van Gogh
¿Quién pintó El nacimiento de Venus?|Botticelli|Tiziano|Caravaggio
¿Quién pintaba playas valencianas llenas de luz?|Sorolla|Murillo|Zurbarán
¿Quién esculpió el David de Florencia?|Miguel Ángel|Rodin|Bernini
¿Quién esculpió El pensador?|Rodin|Bernini|Chillida
¿En qué museo está La Gioconda?|Louvre|Prado|Thyssen
¿En qué museo están Las meninas?|Prado|Reina Sofía|Thyssen
¿En qué museo está el Guernica?|Reina Sofía|Prado|Louvre
¿De dónde era El Greco?|Grecia|Italia|Toledo
¿Dónde nació Picasso?|Málaga|Barcelona|Madrid
¿Dónde nació Dalí?|Figueras|Cadaqués|Barcelona
¿Quién escribió Romeo y Julieta?|Shakespeare|Dickens|Oscar Wilde
¿Quién escribió Hamlet?|Shakespeare|Goethe|Molière
¿A quién se atribuye La Odisea?|Homero|Virgilio|Sófocles
¿Quién escribió La Divina Comedia?|Dante|Petrarca|Maquiavelo
¿Quién escribió Los miserables?|Victor Hugo|Balzac|Flaubert
¿Quién escribió Veinte mil leguas de viaje submarino?|Julio Verne|Emilio Salgari|Stevenson
¿Quién escribió La isla del tesoro?|Stevenson|Julio Verne|Jack London
¿Quién escribió Oliver Twist?|Dickens|Mark Twain|Kipling
¿Quién escribió Guerra y paz?|Tolstói|Dostoyevski|Chéjov
¿Quién escribió Crimen y castigo?|Dostoyevski|Tolstói|Gógol
¿Quién escribió Drácula?|Bram Stoker|Mary Shelley|Edgar Allan Poe
¿Quién escribió Frankenstein?|Mary Shelley|Bram Stoker|Jane Austen
¿Quién escribió Orgullo y prejuicio?|Jane Austen|Emily Brontë|Virginia Woolf
¿Quién escribió El principito?|Saint Exupéry|Julio Verne|Roald Dahl
¿Quién escribió El señor de los anillos?|Tolkien|Asimov|Orwell
¿Quién escribió la novela 1984?|Orwell|Huxley|Bradbury
¿Quién escribió Yo, robot?|Asimov|Orwell|Tolkien|Sus tres leyes me las sé de memoria.
¿Quién escribió Harry Potter?|Rowling|Tolkien|Agatha Christie
¿Quién escribió Asesinato en el Orient Express?|Agatha Christie|Conan Doyle|Stephen King
¿Quién creó a Sherlock Holmes?|Conan Doyle|Agatha Christie|Edgar Allan Poe
¿Quién escribió La casa de Bernarda Alba?|García Lorca|Machado|Valle Inclán
¿Quién escribió Platero y yo?|Juan Ramón Jiménez|Machado|Miguel Hernández
¿Quién escribió Campos de Castilla?|Machado|Bécquer|Alberti
¿Quién escribió las Rimas y leyendas?|Bécquer|Espronceda|Zorrilla
¿Quién escribió Don Juan Tenorio?|Zorrilla|Calderón|Quevedo
¿Quién escribió La vida es sueño?|Calderón|Tirso de Molina|Góngora
¿Quién escribió Fuenteovejuna?|Lope de Vega|Calderón|Cervantes
¿Quién escribió La Regenta?|Clarín|Galdós|Baroja
¿Quién escribió los Episodios nacionales?|Galdós|Unamuno|Delibes
¿Quién escribió Los santos inocentes?|Delibes|Cela|Umbral
¿Quién escribió La colmena?|Cela|Delibes|Laforet
¿Cómo se llamaba el caballo de don Quijote?|Rocinante|Babieca|Bucéfalo
¿Cómo se llamaba el caballo del Cid?|Babieca|Rocinante|Pegaso
¿Cómo se llamaba el escudero de don Quijote?|Sancho Panza|Lazarillo|Fray Luis
¿Cómo se llamaba la amada de don Quijote?|Dulcinea|Melibea|Julieta
¿De dónde era el Lazarillo?|Tormes|Triana|Toledo
¿Qué dios griego mandaba en el Olimpo?|Zeus|Ares|Apolo
¿Quién era el dios griego del mar?|Poseidón|Hades|Hermes
¿Quién era el dios griego del inframundo?|Hades|Zeus|Dioniso
¿Quién era la diosa griega de la sabiduría?|Atenea|Afrodita|Hera
¿Quién era la diosa romana del amor?|Venus|Minerva|Diana
¿Quién era el dios romano de la guerra?|Marte|Neptuno|Baco
¿Qué ser mitológico tenía serpientes en el pelo?|Medusa|Sirena|Esfinge
¿Qué monstruo vivía en el laberinto de Creta?|Minotauro|Centauro|Cíclope
¿Quién voló demasiado cerca del sol con alas de cera?|Ícaro|Ulises|Perseo
¿Qué héroe tenía el punto débil en el talón?|Aquiles|Hércules|Jasón
¿Cuántos trabajos hizo Hércules?|Doce|Diez|Siete
¿Qué dios nórdico lleva un martillo?|Thor|Odín|Loki
¿Qué idioma hablaban los antiguos romanos?|Latín|Griego|Italiano
¿De qué idioma viene la palabra robot?|Checo|Inglés|Alemán
¿De qué idioma viene la palabra almohada?|Árabe|Latín|Griego
¿Cuántas letras tiene el abecedario español?|27|25|30
¿Cuál es la última letra del alfabeto griego?|Omega|Alfa|Delta
¿Cuál es la primera letra del alfabeto griego?|Alfa|Beta|Omega
"""

    private const val SHOW = """
¿Quién dirigió Titanic?|James Cameron|Steven Spielberg|Ridley Scott
¿Quién dirigió Psicosis?|Hitchcock|Kubrick|Welles
¿Quién dirigió Pulp Fiction?|Tarantino|Scorsese|Coppola
¿Quién dirigió El padrino?|Coppola|Scorsese|Tarantino
¿Quién dirigió la primera Star Wars?|George Lucas|Spielberg|Ridley Scott
¿Quién dirigió Mujeres al borde de un ataque de nervios?|Almodóvar|Amenábar|Berlanga
¿Quién dirigió Bienvenido, míster Marshall?|Berlanga|Buñuel|Almodóvar
¿Quién dirigió Los otros?|Amenábar|Almodóvar|Bayona
¿Quién dirigió Interstellar?|Christopher Nolan|James Cameron|Peter Jackson
¿Quién dirigió las películas de El señor de los anillos?|Peter Jackson|Tim Burton|Guillermo del Toro
¿Qué actor hizo de Indiana Jones?|Harrison Ford|Mel Gibson|Tom Cruise
¿Qué actor hizo de Terminator?|Arnold Schwarzenegger|Sylvester Stallone|Bruce Willis
¿Qué actor hizo de Rocky?|Sylvester Stallone|Arnold Schwarzenegger|Chuck Norris
¿Qué actor hizo de Forrest Gump?|Tom Hanks|Tom Cruise|Kevin Costner
¿Qué actor hizo de Jack Sparrow?|Johnny Depp|Orlando Bloom|Brad Pitt
¿Qué actor protagoniza La jungla de cristal?|Bruce Willis|Mel Gibson|Steven Seagal
¿Qué actriz protagoniza Pretty Woman?|Julia Roberts|Meg Ryan|Demi Moore
¿Qué español ganó el Óscar por No es país para viejos?|Javier Bardem|Antonio Banderas|Luis Tosar
¿Qué española ganó el Óscar por Vicky Cristina Barcelona?|Penélope Cruz|Paz Vega|Maribel Verdú
¿Quién es el padre de Luke Skywalker?|Darth Vader|Han Solo|Obi Wan
¿Cómo se llama la nave de Han Solo?|Halcón Milenario|Estrella de la Muerte|Enterprise
¿De qué color es la piel de los nativos de Avatar?|Azul|Verde|Roja
¿Qué pastilla toma Neo en Matrix?|La roja|La azul|La verde
¿Qué animal es Simba?|León|Tigre|Pantera
¿Qué animal es Dumbo?|Elefante|Ratón|Oso
¿Qué animal es Nemo?|Pez payaso|Tiburón|Cangrejo
¿Qué animal es Bambi?|Ciervo|Conejo|Zorro
¿Cómo se llama el vaquero de Toy Story?|Woody|Buzz|Rex
¿Cómo se llama la reina del hielo de Frozen?|Elsa|Ana|Mérida
¿Cuántos enanitos acompañan a Blancanieves?|Siete|Cinco|Nueve
¿Qué le crece a Pinocho cuando miente?|La nariz|Las orejas|Los pies
¿Qué perdió Cenicienta en el baile?|Un zapato|Un anillo|Un guante
¿En qué se convierte la carroza de Cenicienta a medianoche?|Calabaza|Melón|Sandía
¿En qué ciudad vive Batman?|Gotham|Metrópolis|Springfield
¿En qué ciudad viven los Simpson?|Springfield|Gotham|Metrópolis
¿Qué mineral debilita a Superman?|Kriptonita|Vibranium|Uranio
¿Quién es Spiderman en realidad?|Peter Parker|Clark Kent|Bruce Wayne
¿Quién es Batman en realidad?|Bruce Wayne|Tony Stark|Peter Parker
¿Qué superhéroe es Tony Stark?|Iron Man|Capitán América|Hulk
¿De qué color es Hulk?|Verde|Azul|Rojo
¿Dónde vive Bob Esponja?|En una piña|En un coco|En una concha
¿Cómo se llama el perro de Tintín?|Milú|Idéfix|Snoopy
¿Cómo se llama el perro de Obélix?|Idéfix|Milú|Pluto
¿Quién cayó de pequeño en la marmita de la poción?|Obélix|Astérix|Panorámix
¿Quién dibujó a Mortadelo y Filemón?|Ibáñez|Quino|Uderzo
¿Quién dibujó a Mafalda?|Quino|Ibáñez|Hergé
¿Quién acompaña a Shrek en su primera aventura?|Un asno|Un lobo|Un oso
¿De qué grupo era cantante Freddie Mercury?|Queen|Genesis|Police
¿Quién era el rey del pop?|Michael Jackson|Elvis Presley|Prince
¿Quién era el rey del rock?|Elvis Presley|Chuck Berry|Michael Jackson
¿Quién canta Thriller?|Michael Jackson|Madonna|Stevie Wonder
¿Qué grupo canta Satisfaction?|Rolling Stones|Beatles|Queen
¿Qué grupo canta Hotel California?|Eagles|Dire Straits|Toto
¿Qué grupo canta Dancing Queen?|Abba|Boney M|Bee Gees
¿De qué país era Abba?|Suecia|Noruega|Dinamarca
¿De qué país es el grupo U2?|Irlanda|Escocia|Australia
¿Qué grupo publicó el disco The Wall?|Pink Floyd|Led Zeppelin|Deep Purple
¿Qué grupo tocaba Sultans of Swing?|Dire Straits|Supertramp|Toto
¿Quién canta Mediterráneo?|Serrat|Sabina|Nino Bravo
¿Quién canta Diecinueve días y quinientas noches?|Sabina|Serrat|Aute
¿Quién canta Corazón partío?|Alejandro Sanz|David Bisbal|Pablo Alborán
¿Quién cantaba Libre?|Nino Bravo|Camilo Sesto|Raphael
¿Qué grupo cantaba Hijo de la Luna?|Mecano|Alaska|Duncan Dhu
¿Qué grupo cantaba Entre dos tierras?|Héroes del Silencio|Extremoduro|Radio Futura
¿Quién canta Entre mis recuerdos?|Luz Casal|Rosana|Ana Belén
¿Qué cantaor grabó La leyenda del tiempo?|Camarón|Enrique Morente|Diego el Cigala
¿Quién compuso Las cuatro estaciones?|Vivaldi|Bach|Mozart
¿Quién compuso la sinfonía del Himno de la alegría?|Beethoven|Mozart|Wagner
¿Quién compuso La flauta mágica?|Mozart|Verdi|Haydn
¿Quién compuso El lago de los cisnes?|Chaikovski|Chopin|Stravinski
¿Quién compuso el Concierto de Aranjuez?|Joaquín Rodrigo|Manuel de Falla|Albéniz
¿Quién compuso El amor brujo?|Manuel de Falla|Granados|Turina
¿Qué compositor se quedó sordo?|Beethoven|Vivaldi|Verdi
¿Cuántas cuerdas tiene un violín?|Cuatro|Seis|Cinco
¿A qué familia de instrumentos pertenece la flauta?|Viento|Cuerda|Percusión
¿A qué familia de instrumentos pertenece el tambor?|Percusión|Viento|Cuerda
¿Qué instrumento es típico de Escocia?|Gaita|Acordeón|Arpa
¿Qué instrumento tocaba Louis Armstrong?|Trompeta|Saxofón|Piano
"""

    private const val SPORT = """
¿Cuántos jugadores tiene un equipo de fútbol en el campo?|Once|Diez|Doce
¿Cuántos jugadores tiene un equipo de balonmano en la pista?|Siete|Seis|Ocho
¿Cuántos jugadores tiene un equipo de voleibol en la pista?|Seis|Cinco|Siete
¿Cuántos jugadores por equipo hay en la pista de fútbol sala?|Cinco|Seis|Siete
¿Cada cuántos años hay Mundial de fútbol?|Cuatro|Cinco|Seis
¿Dónde fueron los primeros Juegos Olímpicos modernos?|Atenas|París|Londres
¿Cuántos aros tiene la bandera olímpica?|Cinco|Seis|Siete
¿Qué selección ganó los Mundiales de 1994 y 2002?|Brasil|Argentina|Alemania
¿Quién marcó el gol de España en la final de 2010?|Iniesta|Villa|Torres
¿Quién era el seleccionador de España en el Mundial de 2010?|Vicente del Bosque|Luis Aragonés|Luis Enrique
¿Quién era el portero de España en el Mundial de 2010?|Casillas|Zubizarreta|Arconada
¿De qué país era Maradona?|Argentina|Uruguay|Brasil
¿De qué país era Pelé?|Brasil|Argentina|Colombia
¿De qué país era Johan Cruyff?|Países Bajos|Alemania|Dinamarca
¿De qué país es Cristiano Ronaldo?|Portugal|Brasil|España
¿De qué país es Leo Messi?|Argentina|Chile|Uruguay
¿Cómo se llama el estadio del Barcelona?|Camp Nou|San Mamés|Mestalla
¿Cómo se llama el estadio del Real Madrid?|Santiago Bernabéu|Vicente Calderón|Camp Nou
¿Cómo se llama el estadio del Athletic de Bilbao?|San Mamés|Anoeta|El Sadar
¿Cómo se llama el estadio del Valencia?|Mestalla|La Rosaleda|El Molinón
¿Cómo se llama el estadio del Betis?|Benito Villamarín|Sánchez Pizjuán|Los Cármenes
¿Cómo se llama el estadio del Sevilla?|Sánchez Pizjuán|Benito Villamarín|La Cartuja
¿De qué ciudad es el Celta?|Vigo|La Coruña|Lugo
¿De qué ciudad es Osasuna?|Pamplona|Logroño|Vitoria
¿De qué ciudad es el Sporting?|Gijón|Oviedo|Avilés
¿De qué color es el maillot de líder del Tour de Francia?|Amarillo|Rosa|Rojo
¿De qué color es el maillot de líder del Giro de Italia?|Rosa|Amarillo|Verde
¿Quién ganó cinco Tours seguidos entre 1991 y 1995?|Miguel Induráin|Perico Delgado|Alberto Contador
¿De qué comunidad es Miguel Induráin?|Navarra|Aragón|Asturias
¿Quién ganó el Tour de 1988?|Perico Delgado|Induráin|Bahamontes
¿A qué ciclista llamaban el Águila de Toledo?|Bahamontes|Ocaña|Induráin
¿De dónde es Rafa Nadal?|Manacor|Valencia|Barcelona
¿De qué país es Roger Federer?|Suiza|Austria|Alemania
¿De qué país es Novak Djokovic?|Serbia|Croacia|Rusia
¿En qué superficie se juega Wimbledon?|Hierba|Tierra batida|Moqueta
¿En qué ciudad se juega Wimbledon?|Londres|París|Nueva York
¿A cuántos centímetros del suelo está el aro de baloncesto?|305|250|350
¿Quién llevaba el número 23 en los Chicago Bulls?|Michael Jordan|Magic Johnson|Larry Bird
¿Con qué equipo ganó Pau Gasol dos anillos?|Lakers|Celtics|Bulls
¿En qué deporte destacó Muhammad Ali?|Boxeo|Lucha libre|Atletismo
¿En qué deporte destacó Tiger Woods?|Golf|Tenis|Béisbol
¿En qué deporte destacó Carolina Marín?|Bádminton|Tenis|Esgrima
¿En qué deporte destacó Mireia Belmonte?|Natación|Judo|Gimnasia
¿En qué deporte destacó Javier Fernández, campeón del mundo?|Patinaje artístico|Esquí|Remo
¿En qué deporte destacó Severiano Ballesteros?|Golf|Vela|Pádel
¿En qué deporte destacó Ángel Nieto?|Motociclismo|Ciclismo|Boxeo
¿De qué país es Usain Bolt?|Jamaica|Kenia|Cuba
¿En qué deporte se usa un florete?|Esgrima|Hípica|Béisbol
¿En qué deporte se puede hacer un hoyo en uno?|Golf|Bolos|Billar
¿En qué deporte hay melés?|Rugby|Waterpolo|Hockey
¿De qué color es el cinturón de los maestros de judo más conocido?|Negro|Verde|Naranja
¿De qué país es originario el judo?|Japón|Corea|China
¿De qué país es originario el taekwondo?|Corea|Japón|Tailandia
¿Cuántos metros tiene de largo una piscina olímpica?|50|25|100
¿Cuántas piezas tiene cada jugador de ajedrez al empezar?|16|12|20
¿Qué pieza del ajedrez se mueve en ele?|Caballo|Alfil|Torre
¿Qué pieza del ajedrez solo se mueve en diagonal?|Alfil|Torre|Peón
"""

    private const val FOOD = """
¿Cuál es el ingrediente principal del gazpacho?|Tomate|Zanahoria|Melón
¿Qué llevan las patatas a la riojana?|Chorizo|Gambas|Pulpo
¿De qué comunidad es típica la fabada?|Asturias|Andalucía|Murcia
¿De qué comunidad es típico el pulpo a feira?|Galicia|Cantabria|Navarra
¿De qué ciudad es típico el cocido de garbanzos en tres vuelcos?|Madrid|Bilbao|Cádiz
¿De dónde son típicos los paparajotes?|Murcia|Burgos|Vigo
¿De qué ciudad es famoso el cochinillo asado?|Segovia|Málaga|Alicante
¿De qué ciudad es famosa la morcilla con arroz?|Burgos|Huelva|Lugo
¿De dónde es típica la horchata de chufa?|Valencia|Sevilla|Toledo
¿De qué isla es típica la ensaimada?|Mallorca|Tenerife|Lanzarote
¿De qué islas son típicas las papas arrugadas?|Canarias|Baleares|Azores
¿De qué comunidad es típica la escalivada?|Cataluña|Extremadura|Galicia
¿De dónde es el queso manchego?|La Mancha|Asturias|Menorca
¿De dónde es el queso de Cabrales?|Asturias|Cáceres|Zamora
¿De dónde es el queso Idiazábal?|País Vasco y Navarra|Galicia|Canarias
¿De qué provincia es la torta del Casar?|Cáceres|Salamanca|Huelva
¿De qué provincia es el jamón de Jabugo?|Huelva|Teruel|Granada
¿De dónde es el turrón blando más famoso?|Jijona|Cuenca|Soria
¿De dónde es el cava más conocido?|Cataluña|Galicia|Canarias
¿De dónde es el vino albariño más conocido?|Galicia|Murcia|Aragón
¿De qué provincia es la manzanilla de Sanlúcar?|Cádiz|Málaga|Jaén
¿Qué provincia produce más aceite de oliva en España?|Jaén|Soria|Lugo
¿De qué se hace la sidra?|Manzana|Cebada|Uva
¿De qué cereal se hace sobre todo la cerveza?|Cebada|Arroz|Avena
¿De qué se hace el chocolate?|Cacao|Café|Vainilla
¿De qué se hace el tofu?|Soja|Trigo|Leche
¿De qué se hace el hummus?|Garbanzos|Lentejas|Alubias
¿De qué planta, además de la caña, se saca azúcar?|Remolacha|Zanahoria|Patata
¿De qué país es la pizza?|Italia|Grecia|Francia
¿De qué país es el tiramisú?|Italia|España|Francia
¿De qué país es el queso feta?|Grecia|Alemania|Suiza
¿De qué país es el taco?|México|Cuba|Perú
¿Qué país presume de ceviche como plato nacional?|Perú|Cuba|Bolivia
¿De qué país es el chimichurri?|Argentina|México|Cuba
¿De qué país es el goulash?|Hungría|Portugal|Irlanda
¿De qué país son los pasteles de Belém?|Portugal|Francia|Italia
¿De qué país es el gofre más famoso?|Bélgica|Italia|Portugal
¿De qué país es el kimchi?|Corea|Japón|Vietnam
¿Qué especia da el color amarillo al curry?|Cúrcuma|Canela|Comino
¿Qué ingrediente hace subir el pan?|Levadura|Sal|Aceite
¿Qué lleva siempre una tortilla francesa?|Huevo|Patata|Harina
¿Qué salsa se hace con huevo y aceite?|Mayonesa|Ketchup|Soja
¿Qué salsa lleva albahaca, piñones y queso?|Pesto|Boloñesa|Carbonara
¿Qué lleva el alioli, además de aceite?|Ajo|Cebolla|Tomate
¿Qué fruta tiene las semillas por fuera?|Fresa|Kiwi|Higo
¿Qué fruta amarilla se pela sin cuchillo?|Plátano|Limón|Piña
¿Qué fruto seco lleva el mazapán?|Almendra|Avellana|Cacahuete
¿Qué ciudad es famosa por su mazapán?|Toledo|Cádiz|Murcia
¿Qué se come en España con las campanadas de Nochevieja?|Uvas|Fresas|Cerezas
¿Cuántas uvas se comen en Nochevieja?|Doce|Diez|Quince
¿Qué dulce se come el día de Reyes?|Roscón|Torrijas|Buñuelos
¿Qué dulce se come en Semana Santa?|Torrijas|Turrón|Polvorones
¿Qué pescado son en realidad las anchoas?|Boquerón|Sardina|Merluza
¿Qué marisco tiene pinzas y anda de lado?|Cangrejo|Mejillón|Almeja
¿De qué pez son las huevas del caviar más famoso?|Esturión|Merluza|Sardina
¿Qué hongo muy caro se busca con perros?|Trufa|Champiñón|Níscalo
"""

    private const val MISC = """
¿Cuántas cartas tiene una baraja francesa sin comodines?|52|48|40
¿Qué palo no es de la baraja española?|Picas|Oros|Bastos
¿Qué palo no es de la baraja francesa?|Copas|Tréboles|Diamantes
¿Cuántas fichas tiene un dominó?|28|24|32
¿Cuánto suman las caras opuestas de un dado?|Siete|Seis|Ocho
¿Cuántos días tiene un año bisiesto?|366|365|364
¿Cuántos meses tienen 31 días?|Siete|Seis|Cinco
¿Qué mes es el más corto?|Febrero|Abril|Junio
¿Cuántas semanas tiene un año, más o menos?|52|48|60
¿Cuántos años tiene un lustro?|Cinco|Diez|Quince
¿Cuántos años tiene una década?|Diez|Cinco|Veinte
¿Cuántos años son unas bodas de plata?|25|20|50
¿Cuántos años son unas bodas de oro?|50|25|40
¿Qué día es San Valentín?|Catorce de febrero|Diez de marzo|Veinte de abril
¿Qué día es el Día de los Inocentes en España?|28 de diciembre|15 de abril|31 de octubre
¿Qué noche se encienden las hogueras de San Juan?|23 de junio|15 de agosto|5 de enero
¿En qué ciudad se celebran las Fallas más famosas?|Valencia|Murcia|Zaragoza
¿En qué ciudad se celebran los Sanfermines?|Pamplona|Bilbao|Logroño
¿En qué pueblo se celebra la Tomatina?|Buñol|Ronda|Haro
¿Qué ciudad es famosa por las chirigotas de su carnaval?|Cádiz|Jaén|Córdoba
¿En qué isla canaria es más famoso el carnaval?|Tenerife|El Hierro|La Gomera
¿Qué colores mezclas para hacer verde?|Azul y amarillo|Rojo y azul|Rojo y amarillo
¿Qué colores mezclas para hacer naranja?|Rojo y amarillo|Azul y rojo|Verde y azul
¿Qué colores mezclas para hacer morado?|Rojo y azul|Amarillo y azul|Verde y rojo
¿Qué signo del zodiaco es un cangrejo?|Cáncer|Escorpio|Piscis
¿Qué signo del zodiaco es una balanza?|Libra|Virgo|Aries
¿Qué signo del zodiaco es un toro?|Tauro|Leo|Aries
¿Qué signo del zodiaco son unos peces?|Piscis|Acuario|Cáncer
¿Cuántos signos tiene el zodiaco?|Doce|Diez|Quince
¿Cuánto vale la equis en números romanos?|Diez|Cinco|Veinte
¿Cuánto vale la ele en números romanos?|50|100|500
¿Cuánto vale la ce en números romanos?|100|50|500
¿Cuánto vale la eme en números romanos?|1000|100|500
¿Qué moneda se usa en el Reino Unido?|Libra|Euro|Corona
¿Qué moneda se usa en Estados Unidos?|Dólar|Libra|Peso
¿Qué moneda se usaba en España antes del euro?|Peseta|Franco|Lira
¿Qué moneda se usaba en Italia antes del euro?|Lira|Franco|Marco
¿Qué moneda se usaba en Alemania antes del euro?|Marco|Franco|Florín
¿Qué moneda se usa en Suiza?|Franco|Euro|Corona
¿Qué moneda se usa en la India?|Rupia|Yen|Rublo
¿Qué moneda se usa en Rusia?|Rublo|Rupia|Corona
¿Cuántas pesetas valía un euro, más o menos?|166|100|200
¿Qué teléfono de emergencias vale en toda Europa?|112|911|061
¿Qué empresa creó el iPhone?|Apple|Nokia|Samsung
¿Quién fundó Microsoft junto a Paul Allen?|Bill Gates|Steve Jobs|Elon Musk
¿Quién fundó Apple junto a Wozniak?|Steve Jobs|Bill Gates|Jeff Bezos
¿De qué color es la caja negra de un avión?|Naranja|Negra|Azul
¿Qué piedra preciosa es roja?|Rubí|Esmeralda|Zafiro
¿Qué piedra preciosa es verde?|Esmeralda|Rubí|Amatista
¿Qué piedra preciosa suele ser azul?|Zafiro|Rubí|Ámbar
¿Qué animal produce perlas?|Ostra|Cangrejo|Erizo de mar
¿Qué idioma se habla en Austria?|Alemán|Húngaro|Italiano
¿Qué idioma se habla en Egipto?|Árabe|Turco|Persa
¿Qué idioma se habla en Países Bajos?|Neerlandés|Danés|Alemán
¿Cómo se dice gracias en alemán?|Danke|Merci|Grazie
¿Cómo se dice gracias en japonés?|Arigato|Danke|Spasiba
¿Cómo se dice hola en francés?|Bonjour|Ciao|Hallo
¿Qué profesional estudia las estrellas?|Astrónomo|Geólogo|Biólogo
¿Qué profesional estudia los fósiles?|Paleontólogo|Meteorólogo|Cardiólogo
¿Qué profesional arregla zapatos?|Zapatero|Sastre|Herrero
¿Dónde se prestan libros?|Biblioteca|Papelería|Ferretería
¿Qué colecciona un filatélico?|Sellos|Monedas|Discos
¿Qué colecciona un numismático?|Monedas|Sellos|Relojes
"""

    private const val CARS = """
¿De qué país es Volvo de origen?|Suecia|Alemania|Noruega
¿De qué país es Toyota?|Japón|Corea|China
¿De qué país es Hyundai?|Corea del Sur|Japón|China
¿De qué país es Skoda?|República Checa|Polonia|Rusia
¿De qué país es Peugeot?|Francia|Italia|Bélgica
¿De qué país es Lamborghini?|Italia|España|Francia
¿De qué país es Dacia?|Rumanía|Bulgaria|Hungría
¿De qué país es Porsche?|Alemania|Austria|Italia
¿De qué país es Seat?|España|Portugal|Italia
¿En qué ciudad está la sede de Mercedes?|Stuttgart|Múnich|Colonia
¿En qué ciudad está la sede de Volkswagen?|Wolfsburgo|Berlín|Hamburgo
¿En qué ciudad nació Fiat?|Turín|Roma|Nápoles
¿En qué localidad tiene Seat su gran fábrica?|Martorell|Figueruelas|Almusafes
¿Cuántos aros tiene el logo de Audi?|Cuatro|Cinco|Seis
¿Qué animal hay en el logo de Ferrari?|Un caballo|Un toro|Un león
¿Qué animal hay en el logo de Lamborghini?|Un toro|Un caballo|Un jaguar
¿Qué animal hay en el logo de Peugeot?|Un león|Un tigre|Un lobo
¿Qué forma tiene el logo de Mercedes?|Estrella|Rombo|Óvalo
¿Qué forma tiene el logo de Renault?|Rombo|Estrella|Triángulo
¿De qué colores es el centro del logo de BMW?|Azul y blanco|Rojo y negro|Verde y blanco
¿Qué parte de un BMW se conoce como los riñones?|La parrilla|Los faros|Las llantas
¿Qué coche alemán llamamos Escarabajo?|Volkswagen|Opel|Audi
¿Qué marca francesa hizo el dos caballos?|Citroën|Renault|Simca
¿Qué coche español de los sesenta era pequeño y redondeado?|Seat seiscientos|Seat Panda|Seat Ibiza
¿Qué marca fabricó el Testarossa?|Ferrari|Maserati|Porsche
¿Qué marca fabrica el 911?|Porsche|Audi|Jaguar
¿Qué marca fabrica el Golf?|Volkswagen|Ford|Opel
¿Qué marca fabrica el Mustang?|Ford|Chevrolet|Dodge
¿Qué marca fabrica el Corvette?|Chevrolet|Ford|Cadillac
¿Qué marca fabricó el Delta Integrale de rallyes?|Lancia|Fiat|Alfa Romeo
¿Qué marca de coche conduce James Bond en Goldfinger?|Aston Martin|Jaguar|Bentley
¿Cómo se llamaba el coche fantástico que hablaba?|Kitt|Herbie|Bumblebee|Un colega.
¿Qué coche con el número 53 tenía vida propia en el cine?|Herbie|Kitt|Christine
¿Qué hace el turbo?|Meter más aire al motor|Enfriar los frenos|Limpiar el aceite
¿Qué sistema evita que se bloqueen las ruedas al frenar?|Abs|Gps|Led
¿Qué pedal se pisa para cambiar de marcha?|Embrague|Freno|Acelerador
¿Qué pieza deja que las ruedas giren a distinta velocidad en las curvas?|Diferencial|Radiador|Alternador
¿Qué pieza carga la batería con el motor en marcha?|Alternador|Carburador|Radiador
¿Qué pieza reduce la contaminación del escape?|Catalizador|Alternador|Embrague
¿Cuál es el límite general en una carretera convencional española?|90|100|80
¿De qué color son las señales de obligación?|Azul|Rojo|Amarillo
¿Qué forma tienen las señales de peligro?|Triángulo|Círculo|Cuadrado
¿Qué forma tienen las señales de prohibición?|Círculo|Triángulo|Rombo
¿Qué significa la señal triangular con la punta hacia abajo?|Ceda el paso|Stop|Aparcamiento
¿Qué piloto ganó siete mundiales con Benetton y Ferrari?|Michael Schumacher|Ayrton Senna|Niki Lauda
¿De qué país era Ayrton Senna?|Brasil|Portugal|Argentina
¿De qué país era Niki Lauda?|Austria|Alemania|Suiza
¿De dónde es Fernando Alonso?|Oviedo|Madrid|Valencia
¿Con qué equipo ganó Fernando Alonso sus mundiales?|Renault|Ferrari|McLaren
¿En qué ganó dos mundiales Carlos Sainz padre?|Rallyes|Fórmula Uno|Motociclismo
¿Cuántas horas dura la carrera más famosa de Le Mans?|24|12|48
¿Qué rally cruzaba el desierto hasta Senegal?|París Dakar|Montecarlo|Safari
¿En qué localidad está el circuito de Cataluña?|Montmeló|Jarama|Cheste
¿Qué circuito alemán llaman el Infierno Verde?|Nürburgring|Hockenheim|Monza
¿En qué circuito belga está la curva Eau Rouge?|Spa|Zolder|Silverstone
¿De qué color eran tradicionalmente los coches de carreras italianos?|Rojo|Verde|Azul
¿De qué color eran tradicionalmente los coches de carreras ingleses?|Verde|Rojo|Plata
¿Qué compañía fabricó el modelo T en cadena?|Ford|Opel|Renault
"""

    val ITEMS: List<QuizItem> by lazy {
        listOf(GEO, HISTORY, SCIENCE, ANIMALS, CULTURE, SHOW, SPORT, FOOD, MISC, CARS).flatMap { block ->
            block.lines().filter { it.isNotBlank() }.map { line ->
                val p = line.split('|')
                QuizItem(p[0], p.subList(1, 4), p.getOrNull(4))
            }
        }
    }
}
