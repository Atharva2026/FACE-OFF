package com.faceoff.voice

/**
 * What the phone reads out in the don't-laugh game, in its most serious voice. Set-up, full stop, punchline: the full
 * stop is the pause. Written lines, so the game never waits for the model. None of them is about looks, faces or
 * disability.
 */
val JOKES = listOf(
    "Hostel ki daal mein daal mil gayi. Jaanch chal rahi hai.",
    "Exam mein likha tha, apne shabdon mein samjhaiye. Maine likha, bhai, chhod na.",
    "Alarm subah chhe baje baja. Maine usko samjhaya. Hum dono so gaye.",
    "Nani ne video call uthaya. Aadhe ghante se hum unki chhat dekh rahe hain.",
    "Group project mein chaar log the. Ek ne kaam kiya. Teen ne thank you bola.",
    "Maine gym join kiya. Gym ne mujhe leave kar diya.",
    "Pani puri wale se ek extra puri maangi. Usne aise dekha jaise kidney maang li.",
    "Truck ke peeche likha tha, jagah milne par pass diya jayega. Maine exam mein bhi yahi likh diya.",
    "Aunty ne poocha, beta, kya karte ho? Maine kaha, aunty, koshish.",
    "Viva mein sir ne poocha, yeh kya hai? Maine kaha, sir, main bhi wahi soch raha hoon.",
    "Sharma ji ka beta fail ho gaya. Poori colony mein mithai bati.",
    "Dost ne kaha, bas nikal raha hoon. Dost abhi naha raha hai.",
    "Code pehli baar mein chal gaya. Ab poori team dari hui hai.",
    "Papa ne light band kar di. Hum abhi kamre mein the.",
    "Doctor ne kaha, roz chalo. Toh main roz vada pav lene chalta hoon. Do baar.",
    "Buffalo ne left ka indicator diya. Aur right mud gayi.",
    "Kabootar ne balcony mein ghar bana liya. Ab poochta hai, aap yahan kaise?",
    "Auto wale bhaiya meter se chalne ko maan gaye. Sab log photo le rahe hain.",
    "Judges aa rahe hain. Sab log busy hone ki acting karo.",
    "Mummy ne kaha, paanch minute mein aayi. Woh Tuesday tha.",
)

/** For a player whose smile is on its way up. Said only when the camera really sees it. */
fun tease(who: String, n: Int): String = listOf("$who. Andar se hans rahe ho.", "$who. Main dekh raha hoon.", "$who, khud ko sambhalo.", "$who. I saw that.")[n.mod(4)]
