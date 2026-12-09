package com.example.model

import com.example.data.db.VirtualDeviceEntity
import kotlin.random.Random

enum class SyncInputMode(val label: String) {
    SMART_UNIQUE("Smart Unique"),
    EXACT_SAME("Exact Same")
}

enum class FormFieldCategory(
    val label: String,
    val defaultUniqueInSmartMode: Boolean
) {
    FIRST_NAME("First Name", true),
    LAST_NAME("Last Name", true),
    FULL_NAME("Full Name", true),
    USERNAME("Username", true),
    EMAIL("Email / Gmail", true),
    PHONE("Phone Number", true),
    ADDRESS("Address", true),
    CITY("City", true),
    STATE("State", true),
    PIN_CODE("PIN / Zip", true),
    COUNTRY("Country", false),
    DOB("Date of Birth", true),
    GENDER("Gender", true),
    PASSWORD("Password", false),
    OTP_OR_CODE("OTP / Code", false),
    SEARCH_OR_URL("Search / Query", false),
    GENERIC_TEXT("Text Field", true);

    companion object {
        fun fromKey(key: String?): FormFieldCategory =
            entries.find { it.name.equals(key, ignoreCase = true) } ?: GENERIC_TEXT
    }
}

data class VirtualPersona(
    val firstName: String,
    val lastName: String,
    val username: String,
    val email: String,
    val phone: String,
    val streetAddress: String,
    val city: String,
    val state: String,
    val pinCode: String,
    val country: String,
    val dob: String,
    val gender: String,
    val defaultPassword: String
)

private data class CityLocaleSeed(
    val city: String,
    val state: String,
    val pinBase: Int,
    val streets: List<String>
)

object VirtualIdentityCatalog {

    private var rollingCounter = 100

    private val maleFirstNames = listOf(
        "Aarav", "Vivaan", "Aditya", "Vihaan", "Arjun", "Sai", "Reyansh", "Ayaan",
        "Krishna", "Ishaan", "Shaurya", "Atharva", "Kabir", "Rohan", "Karan", "Dev",
        "Nikhil", "Siddharth", "Pranav", "Harsh", "Yash", "Manish", "Rahul", "Tarun",
        "Vikram", "Rishabh", "Ankit", "Gaurav", "Daniel", "Lucas"
    )

    private val femaleFirstNames = listOf(
        "Ananya", "Diya", "Priya", "Aadhya", "Saanvi", "Isha", "Kavya", "Meera",
        "Neha", "Riya", "Pooja", "Sneha", "Nandini", "Tanvi", "Shreya", "Aditi",
        "Nisha", "Simran", "Khushi", "Muskan", "Kritika", "Palak", "Tanya", "Aarti",
        "Swati", "Divya", "Komal", "Sakshi", "Elena", "Maya"
    )

    private val lastNames = listOf(
        "Sharma", "Verma", "Patel", "Gupta", "Mehta", "Nair", "Reddy", "Iyer",
        "Singh", "Kumar", "Joshi", "Rao", "Das", "Malhotra", "Kapoor", "Chauhan",
        "Agarwal", "Bansal", "Kulkarni", "Deshmukh", "Chopra", "Bhat", "Saxena",
        "Mishra", "Pandey", "Tiwari", "Sinha", "Yadav", "Thakur", "Menon", "Bose",
        "Sen", "Sood", "Khanna", "Bhatia"
    )

    private val citySeeds = listOf(
        CityLocaleSeed("Bengaluru", "Karnataka", 560001, listOf("MG Road", "100 Feet Rd, Indiranagar", "12th Main, Koramangala", "Whitefield Main Rd")),
        CityLocaleSeed("Mumbai", "Maharashtra", 400001, listOf("Linking Rd, Bandra", "SV Road, Andheri West", "Marine Drive", "Powai Lake Rd")),
        CityLocaleSeed("New Delhi", "Delhi", 110001, listOf("Connaught Place", "Saket District Centre", "Lajpat Nagar II", "Rajouri Garden")),
        CityLocaleSeed("Pune", "Maharashtra", 411001, listOf("FC Road", "Baner High Street", "Koregaon Park Lane 5", "Viman Nagar")),
        CityLocaleSeed("Hyderabad", "Telangana", 500001, listOf("Banjara Hills Rd 12", "HITEC City Main", "Jubilee Hills", "Madhapur")),
        CityLocaleSeed("Jaipur", "Rajasthan", 302001, listOf("MI Road", "Malviya Nagar", "Vaishali Nagar", "C-Scheme")),
        CityLocaleSeed("Ahmedabad", "Gujarat", 380001, listOf("SG Highway", "CG Road", "Satellite Rd", "Prahlad Nagar")),
        CityLocaleSeed("Chennai", "Tamil Nadu", 600001, listOf("Anna Salai", "T Nagar", "Adyar Main Rd", "Velachery Bypass")),
        CityLocaleSeed("Kolkata", "West Bengal", 700001, listOf("Park Street", "Salt Lake Sector V", "Ballygunge", "New Town")),
        CityLocaleSeed("Lucknow", "Uttar Pradesh", 226001, listOf("Hazratganj", "Gomti Nagar", "Aliganj", "Indira Nagar"))
    )

    private val phonePrefixes = listOf("98", "97", "96", "91", "88", "87", "81", "79", "70", "93")
    private val emailDomains = listOf("gmail.com", "gmail.com", "gmail.com", "outlook.com", "yahoo.com")

    fun generateUniquePersona(seedOffset: Int = 0): VirtualPersona {
        val seq = (++rollingCounter) + seedOffset
        val isFemale = (seq + Random.nextInt(2)) % 2 == 1
        val first = if (isFemale) femaleFirstNames.random() else maleFirstNames.random()
        val last = lastNames.random()
        val gender = if (isFemale) "Female" else "Male"

        val suffixNum = ((seq * 17) + Random.nextInt(10, 999)) % 9900 + 100
        val cleanFirst = first.lowercase().filter { it.isLetter() }
        val cleanLast = last.lowercase().filter { it.isLetter() }
        val username = "${cleanFirst}_${cleanLast}$suffixNum"
        val domain = emailDomains.random()
        val email = "$cleanFirst.$cleanLast$suffixNum@$domain"

        val prefix = phonePrefixes.random()
        val mid = Random.nextInt(1000, 9999)
        val tail = Random.nextInt(1000, 9999)
        val phone = "$prefix$mid$tail"

        val locale = citySeeds.random()
        val houseNo = Random.nextInt(12, 498)
        val street = locale.streets.random()
        val streetAddress = "$houseNo, $street"
        val pinCode = (locale.pinBase + Random.nextInt(1, 78)).toString()

        val year = Random.nextInt(1993, 2004)
        val month = Random.nextInt(1, 13).toString().padStart(2, '0')
        val day = Random.nextInt(1, 28).toString().padStart(2, '0')
        val dob = "$year-$month-$day"

        val defaultPassword = "${cleanFirst.take(3).replaceFirstChar { it.uppercase() }}@${Random.nextInt(1000, 9999)}!"

        return VirtualPersona(
            firstName = first,
            lastName = last,
            username = username,
            email = email,
            phone = phone,
            streetAddress = streetAddress,
            city = locale.city,
            state = locale.state,
            pinCode = pinCode,
            country = "India",
            dob = dob,
            gender = gender,
            defaultPassword = defaultPassword
        )
    }

    /**
     * Resolves what value a target VM should receive when [sourceVmId] types [rawTypedValue]
     * into a field classified as [category].
     */
    fun resolveSyncedInputValue(
        targetVm: VirtualDeviceEntity,
        sourceVmId: Long,
        category: FormFieldCategory,
        rawTypedValue: String,
        syncMode: SyncInputMode,
        perFieldUniqueOverride: Boolean? = null
    ): String {
        if (targetVm.id == sourceVmId) return rawTypedValue
        if (rawTypedValue.isEmpty()) return ""

        val useUnique = when {
            perFieldUniqueOverride != null -> perFieldUniqueOverride
            syncMode == SyncInputMode.EXACT_SAME -> false
            else -> category.defaultUniqueInSmartMode
        }
        if (!useUnique) return rawTypedValue

        return when (category) {
            FormFieldCategory.FIRST_NAME -> targetVm.personaFirstName
            FormFieldCategory.LAST_NAME -> targetVm.personaLastName
            FormFieldCategory.FULL_NAME -> targetVm.personaFullName
            FormFieldCategory.USERNAME -> targetVm.personaUsername
            FormFieldCategory.EMAIL -> targetVm.personaEmail
            FormFieldCategory.PHONE -> targetVm.personaPhone
            FormFieldCategory.ADDRESS -> targetVm.personaAddress
            FormFieldCategory.CITY -> targetVm.personaCity
            FormFieldCategory.STATE -> targetVm.personaState
            FormFieldCategory.PIN_CODE -> targetVm.personaPinCode
            FormFieldCategory.COUNTRY -> targetVm.personaCountry
            FormFieldCategory.DOB -> targetVm.personaDob
            FormFieldCategory.GENDER -> targetVm.personaGender
            FormFieldCategory.PASSWORD -> targetVm.personaPassword
            FormFieldCategory.OTP_OR_CODE,
            FormFieldCategory.SEARCH_OR_URL -> rawTypedValue
            FormFieldCategory.GENERIC_TEXT -> {
                val tag = ((targetVm.id * 13L) % 89L + 10L).toInt()
                val trimmed = rawTypedValue.trim()
                if (trimmed.all { it.isDigit() } && trimmed.length >= 4) {
                    trimmed.dropLast(2) + tag.toString()
                } else {
                    "$trimmed $tag"
                }
            }
        }
    }
}
