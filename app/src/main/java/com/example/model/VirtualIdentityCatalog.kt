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

enum class IdentityCountry(
    val code: String,
    val displayName: String,
    val phoneDialPrefix: String,
    val defaultTimeZoneId: String,
    val jsLocaleTag: String,
    val acceptLanguageHeader: String
) {
    INDIA("IN", "India", "+91", "Asia/Kolkata", "en-IN", "en-IN,en-US;q=0.9,en;q=0.8"),
    PAKISTAN("PK", "Pakistan", "+92", "Asia/Karachi", "en-PK", "en-PK,en-GB;q=0.9,en;q=0.8"),
    UNITED_STATES("US", "United States", "+1", "America/New_York", "en-US", "en-US,en;q=0.9"),
    UNITED_KINGDOM("UK", "United Kingdom", "+44", "Europe/London", "en-GB", "en-GB,en-US;q=0.9,en;q=0.8"),
    UAE("AE", "United Arab Emirates", "+971", "Asia/Dubai", "en-AE", "en-AE,ar-AE;q=0.9,en;q=0.8"),
    BANGLADESH("BD", "Bangladesh", "+880", "Asia/Dhaka", "en-BD", "en-BD,bn-BD;q=0.9,en;q=0.8"),
    INDONESIA("ID", "Indonesia", "+62", "Asia/Jakarta", "id-ID", "id-ID,en-US;q=0.9,en;q=0.8");

    companion object {
        fun fromNameOrCode(raw: String?): IdentityCountry {
            val q = raw?.trim().orEmpty()
            if (q.isEmpty()) return INDIA
            return entries.find {
                it.displayName.equals(q, ignoreCase = true) ||
                    it.code.equals(q, ignoreCase = true) ||
                    it.name.equals(q, ignoreCase = true)
            } ?: when {
                q.contains("pak", ignoreCase = true) -> PAKISTAN
                q.contains("usa", ignoreCase = true) || q.contains("america", ignoreCase = true) -> UNITED_STATES
                q.contains("britain", ignoreCase = true) || q.contains("england", ignoreCase = true) -> UNITED_KINGDOM
                q.contains("emirates", ignoreCase = true) || q.contains("dubai", ignoreCase = true) -> UAE
                q.contains("bangla", ignoreCase = true) -> BANGLADESH
                q.contains("indo", ignoreCase = true) -> INDONESIA
                else -> INDIA
            }
        }
    }
}

data class VirtualGeoTimezoneProfile(
    val country: IdentityCountry,
    val city: String,
    val state: String,
    val timeZoneId: String,
    val utcOffsetMinutes: Int,
    val jsLocaleTag: String,
    val acceptLanguageHeader: String,
    val latitude: Double,
    val longitude: Double
) {
    val gmtLabel: String
        get() {
            val sign = if (utcOffsetMinutes >= 0) "+" else "-"
            val absMin = kotlin.math.abs(utcOffsetMinutes)
            val hrs = absMin / 60
            val mins = absMin % 60
            return if (mins == 0) "UTC$sign$hrs"
            else String.format(java.util.Locale.US, "UTC%s%d:%02d", sign, hrs, mins)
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
    val pinGenerator: () -> String,
    val streets: List<String>,
    val latitude: Double,
    val longitude: Double,
    val timeZoneId: String
)

private data class CountryLocaleData(
    val country: IdentityCountry,
    val maleFirstNames: List<String>,
    val femaleFirstNames: List<String>,
    val lastNames: List<String>,
    val cities: List<CityLocaleSeed>,
    val phoneGenerator: () -> String,
    val emailDomains: List<String>
)

object VirtualIdentityCatalog {

    private var rollingCounter = 100

    private val indiaData = CountryLocaleData(
        country = IdentityCountry.INDIA,
        maleFirstNames = listOf(
            "Aarav", "Vivaan", "Aditya", "Vihaan", "Arjun", "Sai", "Reyansh", "Ayaan",
            "Krishna", "Ishaan", "Shaurya", "Atharva", "Kabir", "Rohan", "Karan", "Dev",
            "Nikhil", "Siddharth", "Pranav", "Harsh", "Yash", "Manish", "Rahul", "Tarun",
            "Vikram", "Rishabh", "Ankit", "Gaurav", "Rajesh", "Suresh", "Amit", "Deepak",
            "Mohit", "Varun", "Kunal", "Saurabh", "Ashish", "Pankaj", "Vivek", "Abhishek",
            "Lakshya", "Tanmay", "Shubham", "Nitin", "Akash", "Mayank", "Tejas", "Kartik",
            "Raghav", "Devansh"
        ),
        femaleFirstNames = listOf(
            "Ananya", "Diya", "Priya", "Aadhya", "Saanvi", "Isha", "Kavya", "Meera",
            "Neha", "Riya", "Pooja", "Sneha", "Nandini", "Tanvi", "Shreya", "Aditi",
            "Nisha", "Simran", "Khushi", "Muskan", "Kritika", "Palak", "Tanya", "Aarti",
            "Swati", "Divya", "Komal", "Sakshi", "Anjali", "Radhika", "Kajal", "Payal",
            "Pallavi", "Vaishnavi", "Bhavna", "Garima", "Manisha", "Shalini", "Monika", "Nidhi",
            "Ritu", "Kiran", "Sonali", "Megha", "Sonal", "Aakanksha", "Prerna", "Sanya",
            "Avantika", "Jhanvi"
        ),
        lastNames = listOf(
            "Sharma", "Verma", "Patel", "Gupta", "Mehta", "Nair", "Reddy", "Iyer",
            "Singh", "Kumar", "Joshi", "Rao", "Das", "Malhotra", "Kapoor", "Chauhan",
            "Agarwal", "Bansal", "Kulkarni", "Deshmukh", "Chopra", "Bhat", "Saxena", "Mishra",
            "Pandey", "Tiwari", "Sinha", "Yadav", "Thakur", "Menon", "Bose", "Sen",
            "Sood", "Khanna", "Bhatia", "Dubey", "Shukla", "Choudhary", "Jain", "Rawat"
        ),
        cities = listOf(
            CityLocaleSeed("Bengaluru", "Karnataka", { (560001 + Random.nextInt(1, 95)).toString() }, listOf("MG Road", "100 Feet Rd, Indiranagar", "12th Main, Koramangala", "Whitefield Main Rd"), 12.9716, 77.5946, "Asia/Kolkata"),
            CityLocaleSeed("Mumbai", "Maharashtra", { (400001 + Random.nextInt(1, 95)).toString() }, listOf("Linking Rd, Bandra", "SV Road, Andheri West", "Marine Drive", "Powai Lake Rd"), 19.0760, 72.8777, "Asia/Kolkata"),
            CityLocaleSeed("New Delhi", "Delhi", { (110001 + Random.nextInt(1, 95)).toString() }, listOf("Connaught Place", "Saket District Centre", "Lajpat Nagar II", "Rajouri Garden"), 28.6139, 77.2090, "Asia/Kolkata"),
            CityLocaleSeed("Pune", "Maharashtra", { (411001 + Random.nextInt(1, 60)).toString() }, listOf("FC Road", "Baner High Street", "Koregaon Park Lane 5", "Viman Nagar"), 18.5204, 73.8567, "Asia/Kolkata"),
            CityLocaleSeed("Hyderabad", "Telangana", { (500001 + Random.nextInt(1, 85)).toString() }, listOf("Banjara Hills Rd 12", "HITEC City Main", "Jubilee Hills", "Madhapur"), 17.3850, 78.4867, "Asia/Kolkata"),
            CityLocaleSeed("Jaipur", "Rajasthan", { (302001 + Random.nextInt(1, 45)).toString() }, listOf("MI Road", "Malviya Nagar", "Vaishali Nagar", "C-Scheme"), 26.9124, 75.7873, "Asia/Kolkata"),
            CityLocaleSeed("Ahmedabad", "Gujarat", { (380001 + Random.nextInt(1, 65)).toString() }, listOf("SG Highway", "CG Road", "Satellite Rd", "Prahlad Nagar"), 23.0225, 72.5714, "Asia/Kolkata"),
            CityLocaleSeed("Chennai", "Tamil Nadu", { (600001 + Random.nextInt(1, 95)).toString() }, listOf("Anna Salai", "T Nagar", "Adyar Main Rd", "Velachery Bypass"), 13.0827, 80.2707, "Asia/Kolkata"),
            CityLocaleSeed("Kolkata", "West Bengal", { (700001 + Random.nextInt(1, 95)).toString() }, listOf("Park Street", "Salt Lake Sector V", "Ballygunge", "New Town"), 22.5726, 88.3639, "Asia/Kolkata"),
            CityLocaleSeed("Lucknow", "Uttar Pradesh", { (226001 + Random.nextInt(1, 35)).toString() }, listOf("Hazratganj", "Gomti Nagar", "Aliganj", "Indira Nagar"), 26.8467, 80.9462, "Asia/Kolkata")
        ),
        phoneGenerator = {
            val prefix = listOf("98", "97", "96", "91", "88", "87", "81", "79", "70", "93").random()
            "$prefix${Random.nextInt(1000, 9999)}${Random.nextInt(1000, 9999)}"
        },
        emailDomains = listOf("gmail.com", "gmail.com", "gmail.com", "outlook.com", "yahoo.com")
    )

    private val pakistanData = CountryLocaleData(
        country = IdentityCountry.PAKISTAN,
        maleFirstNames = listOf(
            "Hamza", "Bilal", "Usman", "Zain", "Saad", "Talha", "Hassan", "Farhan",
            "Kashif", "Danish", "Imran", "Kamran", "Faisal", "Tariq", "Salman", "Adnan",
            "Asad", "Waqas", "Adeel", "Fahad", "Haris", "Junaid", "Arslan", "Umair",
            "Shoaib", "Noman", "Yasir", "Rizwan", "Shahzaib", "Awais", "Mubashir", "Umer",
            "Taimoor", "Ahsan", "Zeeshan", "Sohail", "Nadeem", "Waseem", "Naveed", "Atif",
            "Babur", "Huzaifa", "Moiz", "Ayan", "Hammad", "Sameer", "Daniyal", "Sarmad",
            "Shehryar", "Rehan"
        ),
        femaleFirstNames = listOf(
            "Ayesha", "Fatima", "Hira", "Sana", "Zainab", "Maryam", "Iqra", "Mahnoor",
            "Sadia", "Amina", "Amna", "Bushra", "Farah", "Rabia", "Sobia", "Kiran",
            "Nimra", "Laiba", "Alina", "Arooj", "Mehwish", "Samina", "Saima", "Saba",
            "Uzma", "Nida", "Hina", "Maham", "Zoya", "Eman", "Rida", "Anum",
            "Komal", "Javeria", "Sumaira", "Asma", "Nadia", "Shazia", "Tahira", "Mariam",
            "Fiza", "Hafsa", "Khadija", "Kinza", "Momina", "Ramsha", "Sidra", "Wajiha",
            "Yusra", "Zunaira"
        ),
        lastNames = listOf(
            "Khan", "Ahmed", "Ali", "Malik", "Raza", "Qureshi", "Sheikh", "Siddiqui",
            "Butt", "Chaudhry", "Abbasi", "Afridi", "Mirza", "Ansari", "Hashmi", "Gillani",
            "Javed", "Tariq", "Hussain", "Mahmood", "Nawaz", "Iqbal", "Farooq", "Rehman",
            "Mughal", "Awan", "Rajput", "Cheema", "Bhatti", "Dar", "Bajwa", "Niazi",
            "Shah", "Bukhari", "Kazmi", "Gondal", "Rana", "Akhtar", "Saleem", "Yousaf"
        ),
        cities = listOf(
            CityLocaleSeed("Lahore", "Punjab", { (54000 + Random.nextInt(1, 900)).toString() }, listOf("Mall Road", "MM Alam Rd, Gulberg III", "DHA Phase 5 Main Blvd", "Model Town Link Rd"), 31.5204, 74.3587, "Asia/Karachi"),
            CityLocaleSeed("Karachi", "Sindh", { (75000 + Random.nextInt(1, 900)).toString() }, listOf("Shahrah-e-Faisal", "Clifton Block 5", "Gulshan-e-Iqbal Block 13", "Tariq Road, PECHS"), 24.8607, 67.0011, "Asia/Karachi"),
            CityLocaleSeed("Islamabad", "Islamabad Capital", { (44000 + Random.nextInt(1, 500)).toString() }, listOf("Jinnah Avenue, Blue Area", "Sector F-10 Markaz", "Sector G-11/3", "Margalla Road F-7"), 33.6844, 73.0479, "Asia/Karachi"),
            CityLocaleSeed("Rawalpindi", "Punjab", { (46000 + Random.nextInt(1, 400)).toString() }, listOf("Murree Road", "Bahria Town Phase 7", "Chaklala Scheme III", "Saddar Bank Rd"), 33.5651, 73.0169, "Asia/Karachi"),
            CityLocaleSeed("Faisalabad", "Punjab", { (38000 + Random.nextInt(1, 300)).toString() }, listOf("D Ground, Peoples Colony", "Canal Road", "Susan Road, Madina Town", "Kohinoor City"), 31.4504, 73.1350, "Asia/Karachi"),
            CityLocaleSeed("Multan", "Punjab", { (60000 + Random.nextInt(1, 300)).toString() }, listOf("Bosan Road", "Gulgasht Colony", "Cantt Abdali Rd", "Model Town Block B"), 30.1575, 71.5249, "Asia/Karachi"),
            CityLocaleSeed("Peshawar", "Khyber Pakhtunkhwa", { (25000 + Random.nextInt(1, 300)).toString() }, listOf("University Road", "Hayatabad Phase 4", "Saddar Road", "Tehkal Payan"), 34.0151, 71.5249, "Asia/Karachi"),
            CityLocaleSeed("Quetta", "Balochistan", { (87300 + Random.nextInt(1, 150)).toString() }, listOf("Jinnah Road", "Zarghoon Road", "Model Town", "Satellite Town"), 30.1798, 66.9750, "Asia/Karachi")
        ),
        phoneGenerator = {
            val prefix = listOf("0300", "0301", "0302", "0312", "0313", "0321", "0333", "0334", "0345", "0346").random()
            "$prefix${Random.nextInt(1000000, 9999999)}"
        },
        emailDomains = listOf("gmail.com", "gmail.com", "outlook.com", "yahoo.com")
    )

    private val usaData = CountryLocaleData(
        country = IdentityCountry.UNITED_STATES,
        maleFirstNames = listOf(
            "Liam", "Noah", "Oliver", "Elijah", "Lucas", "Mason", "Logan", "Ethan",
            "James", "Benjamin", "Jacob", "Michael", "Daniel", "Henry", "Jackson", "Sebastian",
            "Aiden", "Matthew", "Samuel", "David", "Joseph", "Carter", "Owen", "Wyatt",
            "John", "Jack", "Luke", "Dylan", "Grayson", "Levi", "Isaac", "Gabriel",
            "Julian", "Mateo", "Anthony", "Jaxon", "Lincoln", "Joshua", "Christopher", "Andrew",
            "Theodore", "Caleb", "Ryan", "Asher", "Nathan", "Thomas", "Leo", "Isaiah",
            "Charles", "Hudson"
        ),
        femaleFirstNames = listOf(
            "Olivia", "Emma", "Ava", "Charlotte", "Sophia", "Amelia", "Isabella", "Mia",
            "Evelyn", "Harper", "Camila", "Gianna", "Abigail", "Luna", "Ella", "Elizabeth",
            "Sofia", "Emily", "Avery", "Mila", "Scarlett", "Eleanor", "Madison", "Layla",
            "Penelope", "Aria", "Chloe", "Grace", "Ellie", "Nora", "Hazel", "Zoey",
            "Riley", "Victoria", "Lily", "Aurora", "Violet", "Nova", "Hannah", "Emilia",
            "Zoe", "Stella", "Everly", "Isla", "Leah", "Lillian", "Addison", "Willow",
            "Lucy", "Paisley"
        ),
        lastNames = listOf(
            "Smith", "Johnson", "Williams", "Brown", "Jones", "Garcia", "Miller", "Davis",
            "Rodriguez", "Martinez", "Hernandez", "Lopez", "Gonzalez", "Wilson", "Anderson", "Thomas",
            "Taylor", "Moore", "Jackson", "Martin", "Lee", "Perez", "Thompson", "White",
            "Harris", "Sanchez", "Clark", "Ramirez", "Lewis", "Robinson", "Walker", "Young",
            "Allen", "King", "Wright", "Scott", "Torres", "Nguyen", "Hill", "Adams"
        ),
        cities = listOf(
            CityLocaleSeed("Austin", "Texas", { (78701 + Random.nextInt(1, 58)).toString() }, listOf("Congress Ave", "South Lamar Blvd", "Burnet Rd", "E 6th Street"), 30.2672, -97.7431, "America/Chicago"),
            CityLocaleSeed("New York", "New York", { (10001 + Random.nextInt(1, 80)).toString() }, listOf("Lexington Ave", "Broadway", "5th Ave", "Madison Ave"), 40.7128, -74.0060, "America/New_York"),
            CityLocaleSeed("Chicago", "Illinois", { (60601 + Random.nextInt(1, 60)).toString() }, listOf("Michigan Ave", "N Clark St", "W Fullerton Ave", "S Halsted St"), 41.8781, -87.6298, "America/Chicago"),
            CityLocaleSeed("Seattle", "Washington", { (98101 + Random.nextInt(1, 45)).toString() }, listOf("Pike St", "Ballard Ave NW", "Rainier Ave S", "Queen Anne Ave N"), 47.6062, -122.3321, "America/Los_Angeles"),
            CityLocaleSeed("San Diego", "California", { (92101 + Random.nextInt(1, 45)).toString() }, listOf("Market St", "El Cajon Blvd", "Garnet Ave", "University Ave"), 32.7157, -117.1611, "America/Los_Angeles"),
            CityLocaleSeed("Miami", "Florida", { (33101 + Random.nextInt(1, 60)).toString() }, listOf("Brickell Ave", "Biscayne Blvd", "Coral Way", "Collins Ave"), 25.7617, -80.1918, "America/New_York")
        ),
        phoneGenerator = {
            val area = listOf("212", "312", "415", "512", "646", "305", "206", "617").random()
            "$area${Random.nextInt(200, 999)}${Random.nextInt(1000, 9999)}"
        },
        emailDomains = listOf("gmail.com", "outlook.com", "icloud.com", "yahoo.com")
    )

    private val ukData = CountryLocaleData(
        country = IdentityCountry.UNITED_KINGDOM,
        maleFirstNames = listOf(
            "Oliver", "George", "Arthur", "Noah", "Muhammad", "Leo", "Oscar", "Harry",
            "Archie", "Jack", "Henry", "Charlie", "Freddie", "Theodore", "Thomas", "Finley",
            "Theo", "Alfie", "Jacob", "William", "Isaac", "Tommy", "Joshua", "Lucas",
            "Edward", "Harrison", "Sebastian", "Max", "Albie", "Teddy", "Rory", "Jude",
            "Louie", "Roman", "Reuben", "Alexander", "Daniel", "Joseph", "Benjamin", "Adam",
            "Toby", "Callum", "Elliot", "Connor", "Harvey", "Samuel", "Dylan", "Ethan",
            "Liam", "Owen"
        ),
        femaleFirstNames = listOf(
            "Olivia", "Amelia", "Isla", "Ava", "Mia", "Ivy", "Lily", "Isabella",
            "Rosie", "Sophia", "Grace", "Freya", "Willow", "Florence", "Emily", "Poppy",
            "Evie", "Elsie", "Ella", "Sienna", "Sofia", "Phoebe", "Charlotte", "Daisy",
            "Evelyn", "Matilda", "Harper", "Alice", "Ruby", "Millie", "Jessica", "Chloe",
            "Scarlett", "Maisie", "Hannah", "Georgia", "Eleanor", "Imogen", "Harriet", "Zara",
            "Lottie", "Mila", "Holly", "Megan", "Niamh", "Summer", "Bethany", "Clara",
            "Amber", "Erin"
        ),
        lastNames = listOf(
            "Smith", "Jones", "Williams", "Taylor", "Brown", "Davies", "Evans", "Wilson",
            "Thomas", "Roberts", "Johnson", "Lewis", "Walker", "Robinson", "Wood", "Thompson",
            "White", "Watson", "Jackson", "Wright", "Green", "Harris", "Cooper", "King",
            "Lee", "Martin", "Clarke", "James", "Morgan", "Hughes", "Edwards", "Hill",
            "Moore", "Clark", "Harrison", "Scott", "Young", "Morris", "Hall", "Ward"
        ),
        cities = listOf(
            CityLocaleSeed("London", "Greater London", { listOf("SW1A 1AA", "E1 6AN", "W1D 3QU", "NW1 5DB", "SE1 9SG").random() }, listOf("Baker Street", "Oxford Street", "Kingsway", "Bishopsgate"), 51.5074, -0.1278, "Europe/London"),
            CityLocaleSeed("Manchester", "Greater Manchester", { "M${Random.nextInt(1, 20)} ${Random.nextInt(1, 9)}AB" }, listOf("Deansgate", "Oxford Road", "Market Street", "Portland Street"), 53.4808, -2.2426, "Europe/London"),
            CityLocaleSeed("Birmingham", "West Midlands", { "B${Random.nextInt(1, 18)} ${Random.nextInt(1, 9)}CD" }, listOf("New Street", "Broad Street", "Colmore Row", "Corporation St"), 52.4862, -1.8904, "Europe/London"),
            CityLocaleSeed("Leeds", "West Yorkshire", { "LS${Random.nextInt(1, 15)} ${Random.nextInt(1, 9)}EF" }, listOf("Briggate", "The Headrow", "Park Row", "Wellington Street"), 53.8008, -1.5491, "Europe/London"),
            CityLocaleSeed("Edinburgh", "Scotland", { "EH${Random.nextInt(1, 14)} ${Random.nextInt(1, 9)}GH" }, listOf("Princes Street", "George Street", "Royal Mile", "Lothian Road"), 55.9533, -3.1883, "Europe/London")
        ),
        phoneGenerator = {
            "07${Random.nextInt(400, 999)}${Random.nextInt(100000, 999999)}"
        },
        emailDomains = listOf("gmail.com", "outlook.com", "yahoo.co.uk")
    )

    private val uaeData = CountryLocaleData(
        country = IdentityCountry.UAE,
        maleFirstNames = listOf(
            "Mohammed", "Ahmed", "Ali", "Omar", "Zayed", "Rashid", "Khalifa", "Sultan",
            "Hamdan", "Abdullah", "Saeed", "Tariq", "Mansoor", "Majid", "Nasser", "Faisal",
            "Kareem", "Yusuf", "Ibrahim", "Ismail", "Hassan", "Hussain", "Mustafa", "Rami",
            "Sami", "Tamer", "Waleed", "Ziad", "Bassem", "Bilal", "Adel", "Faris",
            "Marwan", "Mazen", "Nabil", "Salim", "Shadi", "Yasser", "Amr", "Hani",
            "Haitham", "Kamil", "Laith", "Munir", "Nader", "Qasim", "Rayan", "Saif",
            "Suhail", "Yazan"
        ),
        femaleFirstNames = listOf(
            "Fatima", "Mariam", "Aisha", "Noura", "Hessa", "Maitha", "Latifa", "Moza",
            "Shamma", "Amna", "Sara", "Reem", "Layla", "Noor", "Dana", "Salma",
            "Yasmine", "Huda", "Lina", "Rania", "Nadine", "Farah", "Jana", "Lama",
            "Maha", "Nada", "Rana", "Samira", "Suha", "Zainab", "Alia", "Amani",
            "Basma", "Dalal", "Ghada", "Hanan", "Iman", "Kholoud", "Lubna", "Malak",
            "Marwa", "May", "Mona", "Nawal", "Rasha", "Rawan", "Sahar", "Samar",
            "Shaima", "Yara"
        ),
        lastNames = listOf(
            "Al Maktoum", "Al Nahyan", "Al Suwaidi", "Al Mansoori", "Al Mazrouei", "Al Ketbi",
            "Al Dhaheri", "Al Nuaimi", "Al Qasimi", "Al Shamsi", "Al Muhairi", "Al Falasi",
            "Al Marri", "Al Ameri", "Al Zaabi", "Al Harthi", "Al Hammadi", "Al Blooshi",
            "Al Hosani", "Al Kaabi", "Al Kuwari", "Haddad", "Khoury", "Mansour",
            "Farah", "Darwish", "Nassar", "Barakat", "Saleh", "Hamdan", "Tawfiq", "Zahrani"
        ),
        cities = listOf(
            CityLocaleSeed("Dubai", "Dubai", { "00000" }, listOf("Sheikh Zayed Rd", "Jumeirah Beach Rd", "Al Wasl Rd", "Business Bay Blvd"), 25.2048, 55.2708, "Asia/Dubai"),
            CityLocaleSeed("Abu Dhabi", "Abu Dhabi", { "00000" }, listOf("Corniche Road", "Hamdan Bin Mohammed St", "Al Reem Island Blvd", "Khalifa St"), 24.4539, 54.3773, "Asia/Dubai"),
            CityLocaleSeed("Sharjah", "Sharjah", { "00000" }, listOf("Al Majaz Waterfront", "King Faisal St", "Al Taawun Rd", "University City Rd"), 25.3463, 55.4209, "Asia/Dubai"),
            CityLocaleSeed("Ajman", "Ajman", { "00000" }, listOf("Sheikh Khalifa Bin Zayed St", "Al Ittihad St", "Ajman Corniche", "Al Jurf St"), 25.4052, 55.5136, "Asia/Dubai")
        ),
        phoneGenerator = {
            val prefix = listOf("050", "052", "054", "055", "056", "058").random()
            "$prefix${Random.nextInt(1000000, 9999999)}"
        },
        emailDomains = listOf("gmail.com", "outlook.com", "yahoo.com")
    )

    private val bangladeshData = CountryLocaleData(
        country = IdentityCountry.BANGLADESH,
        maleFirstNames = listOf(
            "Arafat", "Tanvir", "Shakib", "Tamim", "Mahmud", "Mehedi", "Naim", "Rakib",
            "Sajid", "Tariq", "Imran", "Farhan", "Nafis", "Rafi", "Sadman", "Shafin",
            "Zahin", "Ashik", "Rashed", "Kamrul", "Hasan", "Habib", "Foysal", "Sabbir",
            "Ariful", "Mizan", "Rubel", "Sohel", "Sumon", "Mamun", "Saiful", "Jahid",
            "Riyad", "Nasir", "Mosharraf", "Anis", "Badhon", "Dipu", "Emon", "Fahim",
            "Gias", "Hridoy", "Jamil", "Kawsar", "Limon", "Maruf", "Nabil", "Ovi",
            "Parvez", "Tarek"
        ),
        femaleFirstNames = listOf(
            "Nusrat", "Jannat", "Tasnim", "Sadia", "Mim", "Farzana", "Sumaiya", "Tania",
            "Sultana", "Rima", "Nadia", "Fariha", "Sabina", "Sharmin", "Roksana", "Tahmina",
            "Lamia", "Mehjabin", "Anika", "Maliha", "Samira", "Nabila", "Rubina", "Shirin",
            "Ayesha", "Fatema", "Mitu", "Nishi", "Priya", "Raisa", "Sorna", "Tumpa",
            "Urmi", "Zarin", "Afrin", "Bithi", "Chaiti", "Dipa", "Eshita", "Faria",
            "Humaira", "Israt", "Jui", "Kanak", "Lubna", "Mou", "Nila", "Oishi",
            "Popy", "Ruma"
        ),
        lastNames = listOf(
            "Rahman", "Islam", "Hossain", "Ahmed", "Chowdhury", "Khan", "Miah", "Uddin",
            "Sarkar", "Bhuiyan", "Karim", "Alam", "Haque", "Begum", "Akter", "Khatun",
            "Talukder", "Mazumder", "Howlader", "Patwary", "Mollick", "Biswas", "Saha", "Das",
            "Chakraborty", "Sikder", "Sheikh", "Gazi", "Pradhan", "Mondol", "Dewan", "Siddiqui"
        ),
        cities = listOf(
            CityLocaleSeed("Dhaka", "Dhaka", { (1200 + Random.nextInt(1, 35)).toString() }, listOf("Gulshan Avenue", "Banani Road 11", "Dhanmondi Satmasjid Rd", "Uttara Sector 7"), 23.8103, 90.4125, "Asia/Dhaka"),
            CityLocaleSeed("Chattogram", "Chattogram", { (4000 + Random.nextInt(1, 90)).toString() }, listOf("CDA Avenue", "GEC Circle", "Agrabad Commercial Area", "Nasirabad Housing"), 22.3569, 91.7832, "Asia/Dhaka"),
            CityLocaleSeed("Sylhet", "Sylhet", { (3100 + Random.nextInt(1, 40)).toString() }, listOf("Zindabazar", "Amberkhana", "Shahjalal Upashahar", "Subidbazar"), 24.8949, 91.8687, "Asia/Dhaka"),
            CityLocaleSeed("Rajshahi", "Rajshahi", { (6000 + Random.nextInt(1, 40)).toString() }, listOf("Shaheb Bazar", "Padma Residential", "Upashahar", "Vodra More"), 24.3745, 88.6042, "Asia/Dhaka")
        ),
        phoneGenerator = {
            val prefix = listOf("017", "018", "019", "016", "015", "013").random()
            "$prefix${Random.nextInt(10000000, 99999999)}"
        },
        emailDomains = listOf("gmail.com", "outlook.com", "yahoo.com")
    )

    private val indonesiaData = CountryLocaleData(
        country = IdentityCountry.INDONESIA,
        maleFirstNames = listOf(
            "Aditya", "Agus", "Andi", "Arif", "Bagas", "Bambang", "Bayu", "Budi",
            "Cahyo", "Damar", "Dani", "Dedi", "Dimas", "Dwi", "Eko", "Fajar",
            "Farhan", "Fikri", "Galih", "Gilang", "Hadi", "Hendra", "Irfan", "Ilham",
            "Indra", "Joko", "Kevin", "Kurniawan", "Lukman", "Maulana", "Nanda", "Nugroho",
            "Panji", "Pratama", "Putra", "Rafi", "Rama", "Randi", "Reza", "Rian",
            "Rizky", "Satria", "Sigit", "Slamet", "Taufik", "Teguh", "Wahyu", "Wisnu",
            "Yoga", "Yusuf"
        ),
        femaleFirstNames = listOf(
            "Ayu", "Dewi", "Siti", "Putri", "Wulan", "Fitri", "Rina", "Nia",
            "Dian", "Ratna", "Maya", "Sari", "Indah", "Lestari", "Nadia", "Tari",
            "Anisa", "Aulia", "Bella", "Citra", "Desi", "Dinda", "Eka", "Elsa",
            "Fani", "Gita", "Hana", "Intan", "Kartika", "Laras", "Mega", "Melati",
            "Nabila", "Novita", "Puspita", "Rahma", "Rani", "Rini", "Rosa", "Salma",
            "Sinta", "Suci", "Tiara", "Vina", "Widya", "Yani", "Yuli", "Zahra",
            "Adinda", "Karin"
        ),
        lastNames = listOf(
            "Santoso", "Wijaya", "Saputra", "Pratama", "Kusuma", "Hidayat", "Nugroho", "Setiawan",
            "Permana", "Susanto", "Rahman", "Siregar", "Nasution", "Harahap", "Simanjuntak", "Gunawan",
            "Hartono", "Subekti", "Wibowo", "Purnama", "Suryadi", "Mahendra", "Utomo", "Handoko",
            "Putri", "Sari", "Lestari", "Anggraini", "Wulandari", "Rahmawati", "Puspita", "Kurniawan"
        ),
        cities = listOf(
            CityLocaleSeed("Jakarta", "DKI Jakarta", { (10110 + Random.nextInt(1, 500)).toString() }, listOf("Jl. Jend. Sudirman", "Jl. M.H. Thamrin", "Jl. Kemang Raya", "Jl. Rasuna Said"), -6.2088, 106.8456, "Asia/Jakarta"),
            CityLocaleSeed("Bandung", "West Java", { (40111 + Random.nextInt(1, 200)).toString() }, listOf("Jl. Braga", "Jl. Asia Afrika", "Jl. Dago", "Jl. Setiabudi"), -6.9175, 107.6191, "Asia/Jakarta"),
            CityLocaleSeed("Surabaya", "East Java", { (60111 + Random.nextInt(1, 200)).toString() }, listOf("Jl. Tunjungan", "Jl. Basuki Rahmat", "Jl. Raya Darmo", "Jl. Pemuda"), -7.2575, 112.7521, "Asia/Jakarta"),
            CityLocaleSeed("Denpasar", "Bali", { (80111 + Random.nextInt(1, 200)).toString() }, listOf("Jl. Sunset Road", "Jl. Bypass Ngurah Rai", "Jl. Teuku Umar", "Jl. Gatot Subroto"), -8.6705, 115.2126, "Asia/Makassar")
        ),
        phoneGenerator = {
            val prefix = listOf("0812", "0813", "0821", "0852", "0857", "0878").random()
            "$prefix${Random.nextInt(10000000, 99999999)}"
        },
        emailDomains = listOf("gmail.com", "yahoo.co.id", "outlook.com")
    )

    private val localeByCountry: Map<IdentityCountry, CountryLocaleData> = listOf(
        indiaData,
        pakistanData,
        usaData,
        ukData,
        uaeData,
        bangladeshData,
        indonesiaData
    ).associateBy { it.country }

    fun firstNameCountForCountry(country: IdentityCountry): Int {
        val d = localeByCountry[country] ?: indiaData
        return d.maleFirstNames.size + d.femaleFirstNames.size
    }

    fun generateUniquePersona(
        seedOffset: Int = 0,
        country: IdentityCountry = IdentityCountry.INDIA
    ): VirtualPersona {
        val data = localeByCountry[country] ?: indiaData
        val seq = (++rollingCounter) + seedOffset
        val isFemale = (seq + Random.nextInt(2)) % 2 == 1
        val pool = if (isFemale) data.femaleFirstNames else data.maleFirstNames
        val first = pool[(seq + Random.nextInt(pool.size)) % pool.size]
        val last = data.lastNames[(seq * 3 + Random.nextInt(data.lastNames.size)) % data.lastNames.size]
        val gender = if (isFemale) "Female" else "Male"

        val suffixNum = ((seq * 23) + Random.nextInt(10, 890)) % 9800 + 100
        val cleanFirst = first.lowercase().filter { it.isLetter() }.ifEmpty { "user" }
        val cleanLast = last.lowercase().filter { it.isLetter() }.ifEmpty { "profile" }
        val username = "${cleanFirst}_${cleanLast}$suffixNum"
        val domain = data.emailDomains.random()
        val email = "$cleanFirst.$cleanLast$suffixNum@$domain"

        val phone = data.phoneGenerator()
        val locale = data.cities.random()
        val houseNo = Random.nextInt(10, 480)
        val street = locale.streets.random()
        val streetAddress = "$houseNo, $street"
        val pinCode = locale.pinGenerator()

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
            country = data.country.displayName,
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

    /**
     * Resolves the clipboard text to paste on [targetVmId].
     * Each virtual device retains its own copied text (e.g. its own Temp Mail address or OTP);
     * if a background device hasn't copied anything yet, it falls back to [fallbackClipboard].
     */
    fun resolveClipboardForPaste(
        targetVmClipboard: String,
        fallbackClipboard: String
    ): String = targetVmClipboard.ifBlank { fallbackClipboard }

    fun resolveGeoTimezone(
        vm: VirtualDeviceEntity,
        nowMs: Long = System.currentTimeMillis()
    ): VirtualGeoTimezoneProfile {
        val country = IdentityCountry.fromNameOrCode(vm.personaCountry)
        val countryData = localeByCountry[country] ?: indiaData
        val citySeed = countryData.cities.find {
            it.city.equals(vm.personaCity.trim(), ignoreCase = true)
        } ?: countryData.cities.first()
        val tzId = citySeed.timeZoneId.ifBlank { country.defaultTimeZoneId }
        val offsetMins = java.util.TimeZone.getTimeZone(tzId).getOffset(nowMs) / 60000
        // Deterministic per-VM micro-offset (~1.5km) so parallel devices don't share exact same GPS pin
        val seed = (vm.id.coerceAtLeast(1L) * 37L)
        val latJitter = (((seed % 29L) - 14L) * 0.0011)
        val lngJitter = ((((seed / 7L) % 29L) - 14L) * 0.0011)
        val lat = ((citySeed.latitude + latJitter) * 10000.0).toLong() / 10000.0
        val lng = ((citySeed.longitude + lngJitter) * 10000.0).toLong() / 10000.0
        return VirtualGeoTimezoneProfile(
            country = country,
            city = if (vm.personaCity.isNotBlank()) vm.personaCity else citySeed.city,
            state = if (vm.personaState.isNotBlank()) vm.personaState else citySeed.state,
            timeZoneId = tzId,
            utcOffsetMinutes = offsetMins,
            jsLocaleTag = country.jsLocaleTag,
            acceptLanguageHeader = country.acceptLanguageHeader,
            latitude = lat,
            longitude = lng
        )
    }

    fun generateGsfIdHex(): String {
        val hexChars = "0123456789ABCDEF"
        return buildString(16) {
            repeat(16) {
                append(hexChars[Random.nextInt(hexChars.length)])
            }
        }
    }
}
