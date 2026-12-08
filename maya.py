import datetime
import subprocess
import json
import os
import re
import urllib.request

MODEL = os.path.expanduser("~/MayaAI/models/maya.gguf")
MEMORY = os.path.expanduser("~/MayaAI/memory.json")
API = "http://127.0.0.1:45829/v1/chat/completions"


def load_memory():
    try:
        with open(MEMORY, "r", encoding="utf-8") as f:
            data = json.load(f)
    except Exception:
        data = {}

    data.setdefault("name", "Pramod")
    data.setdefault("assistant", "Maya")
    data.setdefault("language", "Hindi")
    data.setdefault("facts", [])
    data.setdefault("likes", [])
    data.setdefault("learning", [])
    data.setdefault("goals", [])
    data.setdefault("blocked_memory", [])
    data.setdefault("conversation", [])
    return data


memory = load_memory()


def save_memory():
    import tempfile
    directory = os.path.dirname(MEMORY)
    temp_path = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="w", encoding="utf-8", dir=directory,
            prefix=".maya_memory_", suffix=".tmp", delete=False
        ) as f:
            temp_path = f.name
            json.dump(memory, f, ensure_ascii=False, indent=2)
            f.flush()
            os.fsync(f.fileno())
        os.replace(temp_path, MEMORY)
    except Exception:
        if temp_path and os.path.exists(temp_path):
            os.remove(temp_path)
        raise


def is_safe_memory_fact(fact):
    if not isinstance(fact, str):
        return False
    fact = fact.strip()
    low = fact.casefold()
    if len(fact) < 3 or len(fact) > 180:
        return False
    if any(ord(ch) < 32 for ch in fact):
        return False
    if "?" in fact or "क्या" in low or "kya" in low:
        return False

    patterns = [
        r"\bpassword\b", r"\bpasswd\b", r"\botp\b",
        r"\bpin\b", r"\bupi\b", r"\baadhaar\b",
        r"\baadhar\b", r"\bpan card\b",
        r"\bbank account\b", r"पासवर्ड", r"ओटीपी",
        r"पिन", r"आधार", r"पैन कार्ड", r"बैंक खाता",
        r"\b\d{6,}\b",
        r"\b[^\s@]+@[^\s@]+\.[^\s@]+\b"
    ]
    return not any(re.search(x, low) for x in patterns)




def is_memory_blocked(fact):
    text = fact.casefold()

    for token in memory.get("blocked_memory", []):
        token = token.casefold().strip()
        if not token:
            continue

        if token.isascii():
            pattern = r"(?<![a-z0-9])" + re.escape(token) + r"(?![a-z0-9])"
        else:
            pattern = r"(?<!\w)" + re.escape(token) + r"(?!\w)"

        if re.search(pattern, text):
            return True

    return False


def speak(text):
    print("Maya:", text)
    subprocess.run(
        ["termux-tts-speak", text],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL
    )





def auto_save_fact(msg):
    raw = msg.strip()
    low = raw.casefold()

    if not raw or not is_safe_memory_fact(raw):
        return

    negative_words = [
        "pasand nahi", "pasand nahin",
        "पसंद नहीं", "पसंद नही", "नापसंद",
        "don't like", "do not like", "not like"
    ]
    if any(word in low for word in negative_words):
        return

    if is_memory_blocked(raw):
        return

    if "?" in raw or any(x in low for x in ["क्या", "kya"]):
        return

    if any(x in low for x in [
        "yaad rakho", "yad rakho", "याद रखो", "याद रखना"
    ]):
        return

    category = None

    goal_words = [
        "sikhana hai", "seekhna hai", "sikhna hai",
        "सीखना है", "सिखना है", "computer sikhana",
        "excel sikhana"
    ]

    learning_words = [
        "seekh raha", "seekh rahi",
        "sikh raha", "sikh rahi",
        "सीख रहा", "सीख रही",
        "i am learning", "i'm learning"
    ]

    if any(x in low for x in goal_words):
        category = "goals"
    elif any(x in low for x in learning_words):
        category = "learning"
    else:
        like_match = re.fullmatch(
            r"(mujhe|मुझे)\s+(.+?)\s+(pasand|पसंद)"
            r"(?:\s+(hai|है))?[.!।]?",
            low
        )

        preference_match = re.fullmatch(
            r"(mera|meri|मेरा|मेरी)\s+"
            r"(?:pasandida|पसंदीदा)\s+"
            r"(.+?)(?:\s+(?:hai|है))?[.!।]?",
            low
        )

        if like_match or preference_match:
            allowed_items = [
                "aam", "आम", "seb", "सेब",
                "cricket", "क्रिकेट",
                "coffee", "कॉफी", "copy", "कॉपी",
                "chai", "चाय",
                "neela", "नीला", "blue"
            ]

            item = (
                like_match.group(2).strip()
                if like_match
                else preference_match.group(2).strip().split()[-1]
            )

            if item not in allowed_items:
                return

            category = "likes"

    if not category:
        return

    memory.setdefault("facts", [])
    memory.setdefault(category, [])

    def normalize(value):
        value = value.casefold().strip()
        value = re.sub(
            r"\s+(pasand|पसंद)(?:\s+(hai|है))?\s*$",
            "", value
        )
        value = re.sub(r"\s+(hai|है)\s*$", "", value)
        return re.sub(r"[\W_]+", "", value)

    category_value = raw

    if category == "learning":
        match = re.fullmatch(
            r"(?:main|mai|mein|मैं)\s+(.+?)\s+"
            r"(?:sikh|seekh|सीख)\s+"
            r"(?:raha|rahi|रहा|रही)"
            r"(?:\s+(?:hun|hoon|हूँ|हूं))?[.!।]*",
            raw,
            re.IGNORECASE
        )
        if not match:
            return

        category_value = match.group(1).strip()
        category_value = {
            "paithan": "पैठण"
        }.get(category_value.casefold(), category_value)

    facts = memory["facts"]
    entries = memory[category]

    normalized_fact = normalize(raw)
    normalized_category = normalize(category_value)

    add_fact = not any(
        normalize(x) == normalized_fact for x in facts
    )
    add_category = not any(
        normalize(x) == normalized_category for x in entries
    )

    if not add_fact and not add_category:
        return

    if (add_fact and len(facts) >= 100) or (
        add_category and len(entries) >= 100
    ):
        return

    if add_fact:
        facts.append(raw)
    if add_category:
        entries.append(category_value)

    try:
        save_memory()
        print("Maya Memory:", category, "mein safely save ho gaya.")
    except Exception as e:
        if add_fact:
            facts.pop()
        if add_category:
            entries.pop()
        print("Maya Memory: Save failed; changes rolled back.", str(e))

def ask_maya(msg):
    low = msg.lower().strip()

    compact = re.sub(r"[\W_]+", "", low)
    if compact in [
        "maya", "mayaji", "mayasuno", "mayajisuno",
        "माया", "मायाजी", "मायासुनो", "मायाजीसुनो"
    ]:
        return "जी, मैं सुन रही हूँ। बताइए।"

    # Maya ki pehchan ka seedha Hindi jawab
    if any(x in low for x in [
        "tum kaun", "aap kaun", "तुम कौन", "आप कौन"
    ]):
        return "मैं Maya AI हूँ, आपकी हिंदी AI सहायक। मुझे Pramod ने बनाया है।"

    auto_save_fact(msg)

    # Direct Hindi reply for learning statements
    learning_statement = re.search(
        r"(?:main|mai|mein|मैं)\s+(.+?)\s+(?:sikh|seekh|सीख)\s+(?:raha|rahi|रहा|रही)(?:\s+(?:hun|hoon|हूँ|हूं))?",
        low
    )
    if learning_statement and not re.search(r"(?:\bkya\b|क्या)", low):
        subject = learning_statement.group(1).strip()
        subject = {"paithan": "पैठण"}.get(subject.casefold(), subject)
        return "बहुत अच्छा! आप " + subject + " सीख रहे हैं। मैं इसमें आपकी मदद करूँगी।"

    # Simple Hindi greetings
    if low.strip(" .!?।") in ["namaste", "नमस्ते", "namaskar", "नमस्कार"]:
        return "नमस्ते! बताइए, मैं आपकी क्या मदद करूँ?"

    # Clarify incomplete speech recognition
    if re.fullmatch(r"(mujhe|मुझे)\s+se\s+pasand(?:\s+(?:hai|है))?[.!।]?", low):
        return "क्या आप सेब कहना चाहते हैं? कृपया एक बार साफ बोलिए।"

    # Direct replies for known preferences
    simple_like = re.fullmatch(
        r"(mujhe|मुझे)\s+(aam|आम|seb|सेब|cricket|क्रिकेट|coffee|कॉफी|copy|कॉपी|chai|चाय)\s+(pasand|पसंद)(?:\s+(hai|है))?[.!।]?",
        low
    )

    if simple_like:
        item = simple_like.group(2)
        labels = {
            "aam": "आम", "आम": "आम",
            "seb": "सेब", "सेब": "सेब",
            "cricket": "क्रिकेट", "क्रिकेट": "क्रिकेट",
            "chai": "चाय", "चाय": "चाय",
            "coffee": "कॉफी", "कॉफी": "कॉफी",
            "copy": "कॉपी", "कॉपी": "कॉपी"
        }
        if is_memory_blocked(item):
            return "आपने पहले " + labels[item] + " को पसंद न होने की बात कही थी।"
        return "आपको " + labels[item] + " पसंद है।"

    # Recall preferences from short questions
    if low.strip(" .!?।") in ["kya pasand hai", "kya pasand", "क्या पसंद है", "क्या पसंद"]:
        likes = memory.get("likes", [])
        if likes:
            return "आपकी पसंद: " + "। ".join(likes)
        return "अभी आपकी पसंद Memory में सेव नहीं है।"

    # Detect and save negative preferences
    negative_words = [
        "pasand nahi", "pasand nahin",
        "पसंद नहीं", "पसंद नही",
        "don't like", "do not like", "not like", "नापसंद"
    ]

    if any(word in low for word in negative_words):
        items = {
            "aam": ["aam", "आम"],
            "cricket": ["cricket", "क्रिकेट"],
            "coffee": ["coffee", "कॉफी"],
            "copy": ["copy", "कॉपी"],
            "chai": ["chai", "चाय"]
        }

        for name, variants in items.items():
            if any(re.search(r"(?<!\w)" + re.escape(v) + r"(?!\w)", low) for v in variants):
                blocked = memory.setdefault("blocked_memory", [])
                for variant in variants:
                    if variant.casefold() not in [x.casefold() for x in blocked]:
                        blocked.append(variant)

                for category in ["facts", "likes"]:
                    memory[category] = [
                        fact for fact in memory.get(category, [])
                        if not any(
                            re.search(r"(?<!\w)" + re.escape(v) + r"(?!\w)", fact.casefold())
                            for v in variants
                        )
                    ]

                save_memory()
                return "ठीक है, आपको " + name + " पसंद नहीं है।"

    # Delete a saved preference
    if any(x in low for x in [
        "pasand se", "पसंद से"
    ]):
        words = {
            "aam": ["aam", "आम"],
            "cricket": ["cricket", "क्रिकेट"],
            "coffee": ["coffee", "कॉफी"],
            "copy": ["copy", "कॉपी"],
            "chai": ["chai", "चाय"]
        }
        removed = None
        for name, variants in words.items():
            if any(x in low for x in variants):
                memory.setdefault("blocked_memory", [])
                for variant in variants:
                    if variant.lower() not in [
                        x.lower() for x in memory["blocked_memory"]
                    ]:
                        memory["blocked_memory"].append(variant.lower())

                for category in ["facts", "likes"]:
                    memory[category] = [
                        fact for fact in memory.get(category, [])
                        if not any(re.search(r"(?<!\w)" + re.escape(x.casefold()) + r"(?!\w)", fact.casefold()) for x in variants)
                    ]
                removed = name
                break
        if removed:
            save_memory()
            return "ठीक है, आपकी पसंद से " + removed + " हटा दिया है।"
        return "कौन-सी पसंद हटानी है, कृपया उसका नाम बताइए।"


    # Smart Memory Recall V2
    all_memory = any(x in low for x in [
        "meri sabhi", "mere sabhi",
        "sabhi baten", "sabhi baatein",
        "meri sari", "meri saari",
        "meri memory", "what do you remember",
        "मेरी सभी", "मेरी सारी", "मेरी यादें"
    ])

    if all_memory:
        result = []
        for key, label in [
            ("likes", "आपकी पसंद"),
            ("learning", "आप क्या सीख रहे हैं"),
            ("goals", "आपके लक्ष्य")
        ]:
            values = memory.get(key, [])
            if values:
                result.append(label + ": " + "। ".join(values))

        if result:
            return "मुझे आपकी ये बातें याद हैं: " + "। ".join(result)
        return "अभी मेरी Memory में कोई जानकारी सेव नहीं है।"

    # Recall preferences
    if any(x in low for x in [
        "meri pasand", "meri kya pasand",
        "mujhe kya pasand", "what do i like",
        "मेरी पसंद", "मुझे क्या पसंद"
    ]) or ("pasand" in low and ("meri" in low or "मुझे" in low or "मेरी" in low)):
        likes = memory.get("likes", [])
        if likes:
            return "आपकी सभी पसंद: " + "। ".join(likes)
        return "अभी आपकी पसंद Memory में सेव नहीं है।"

    # Recall learning information
    if any(x in low for x in [
        "main kya seekh raha", "main kya sikh raha",
        "main kya seekh rahi", "main kya sikh rahi",
        "main kya-kya seekh", "main kya kya seekh",
        "main kya-kya sikh", "main kya kya sikh",
        "मैं क्या सीख", "मैं क्या-क्या सीख",
        "क्या सीख रहा", "क्या सीख रही"
    ]) or (
        re.search(r"(?:kya|क्या)", low)
        and re.search(r"(?:sikh|seekh|सीख)", low)
    ):
        learning = memory.get("learning", [])
        if learning:
            return "आप ये सीख रहे हैं: " + "। ".join(learning)
        return "अभी आपकी सीखने की जानकारी Memory में नहीं है।"

    # Recall learning goals
    if any(x in low for x in [
        "main kya sikhana chahta",
        "main kya seekhna chahta",
        "main kya sikhna chahta",
        "मैं क्या सीखना चाहता",
        "मैं क्या सिखाना चाहता",
        "मैं क्या-क्या सीखना चाहता",
        "मैं क्या क्या सीखना चाहता",
        "मोबाइल से क्या सीख"
    ]):
        goals = memory.get("goals", [])
        if goals:
            return "आपके सीखने के लक्ष्य हैं: " + "। ".join(goals)
        return "अभी आपके सीखने के लक्ष्य Memory में सेव नहीं हैं।"

    # Personal learning memory
    if ("mobile se kya sikh" in low or
            "mobile se kya seekh" in low or
            "मोबाइल से क्या सीख" in low):
        for fact in memory["facts"]:
            f = fact.lower()
            if "mobile" in f and "computer" in f:
                return "आप मोबाइल से कंप्यूटर सीखना चाहते हैं।"
        return "अभी मुझे यह जानकारी याद नहीं है।"

    if any(x in low for x in [
        "main kya seekh raha", "main kya sikh raha",
        "main kya seekh rahi", "main kya sikh rahi",
        "main kya-kya seekh", "main kya kya seekh", "main kya kya sikh", "मैं क्या सीख",
        "मैं क्या-क्या सीख"
    ]):
        learning = memory.get("learning", [])
        if learning:
            return "आपकी सीखने से जुड़ी बातें: " + "। ".join(learning)
        return "अभी मुझे आपकी सीखने की जानकारी याद नहीं है।"

    if any(x in low for x in [
        "kisne banaya", "kisne banaya hai",
        "who made you", "who created you",
        "किसने बनाया", "किसने बनाया है",
        "तुम्हें किसने बनाया", "तुम्हे किसने बनाया"
    ]):
        return "मुझे Pramod ने बनाया है। मैं Maya AI हूँ और मुझे Pramod ने अपने मोबाइल पर तैयार किया है।"

    if any(x in low for x in [
        "tumhara naam", "aapka naam", "tera naam",
        "तुम्हारा नाम", "आपका नाम", "तेरा नाम"
    ]):
        return "मेरा नाम Maya है।"

    if any(x in low for x in [
        "mera naam", "मेरा नाम", "my name"
    ]):
        return "आपका नाम " + memory["name"] + " है।"

    if "rang" in low or "रंग" in low:
        for fact in memory["facts"]:
            if "neela" in fact.lower() or "नीला" in fact:
                return "आपका पसंदीदा रंग नीला है।"

    # Generic preference update
    if (
        any(x in low for x in ["ki jagah", "ke badle", "की जगह", "के बदले", "instead of"])
        and ("pasand" in low or "पसंद" in low)
    ):
        items = {
            "aam": ["aam", "आम"],
            "seb": ["seb", "सेब"],
            "cricket": ["cricket", "क्रिकेट"],
            "coffee": ["coffee", "कॉफी"],
            "copy": ["copy", "कॉपी"],
            "chai": ["chai", "चाय"]
        }

        old_item = None
        new_item = None

        for name, variants in items.items():
            if any(x in low for x in variants):
                if old_item is None:
                    old_item = name
                else:
                    new_item = name
                    break

        if old_item and new_item and old_item != new_item:
            if is_memory_blocked("Mujhe " + new_item + " pasand"):
                return "यह पसंद पहले हटाई गई थी। पहले इसे Blocklist से हटाना होगा।"

            old_variants = items[old_item]

            for category in ["facts", "likes"]:
                memory[category] = [
                    fact for fact in memory.get(category, [])
                    if not any(x in fact.lower() for x in old_variants)
                ]
                new_fact = "Mujhe " + new_item + " pasand"
                if new_fact not in memory[category]:
                    memory[category].append(new_fact)

            save_memory()
            return "ठीक है, पुरानी पसंद हटाकर अब " + new_item + " याद रख लिया है।"

    if "chai" in low or "चाय" in low:
        for fact in memory["facts"]:
            if "chai" in fact.lower() or "चाय" in fact:
                return "आपको चाय पसंद है।"

    if "cricket" in low or "क्रिकेट" in low:
        for fact in memory["facts"]:
            if "cricket" in fact.lower() or "क्रिकेट" in fact:
                return "आपको क्रिकेट पसंद है।"

    if (
        ("mujhe" in low or "मुझे" in low)
        and ("kya" in low or "क्या" in low)
        and ("pasand" in low or "पसंद" in low)
    ) or "मेरी पसंद" in low or "what do i like" in low:
        likes = memory.get("likes", [])
        if likes:
            return "मुझे आपकी ये पसंद और रुचियाँ याद हैं: " + "। ".join(likes)
        return "अभी आपकी पसंद याद नहीं है।"

    if any(x in low for x in ["yad rakho", "yaad rakho", "याद रखो", "याद रखना"]):
        fact = msg.strip()
        for phrase in ["yaad rakho", "yad rakho", "याद रखो", "याद रखना"]:
            if fact.lower().startswith(phrase.lower()):
                fact = fact[len(phrase):].strip()
                break
        fact = fact.strip(" :।,")
        if not fact:
            return "कृपया बताइए कि क्या याद रखना है।"

        if not is_safe_memory_fact(fact):
            return "यह जानकारी संवेदनशील, अधूरी या बहुत लंबी है। इसे Memory में सेव नहीं किया।"

        if is_memory_blocked(fact):
            return "यह जानकारी पहले हटाई गई थी, इसलिए दोबारा सेव नहीं की।"

        memory.setdefault("facts", [])

        def memory_normalize(value):
            return re.sub(r"[^\w]", "", value.casefold())

        existing = {memory_normalize(x) for x in memory["facts"]}
        if memory_normalize(fact) in existing:
            return "यह जानकारी पहले से Memory में मौजूद है।"

        if len(memory["facts"]) >= 100:
            return "Memory की सीमा पूरी है। कोई पुरानी जानकारी हटाए बिना नई जानकारी सेव नहीं की।"

        memory["facts"].append(fact)
        try:
            save_memory()
        except Exception:
            memory["facts"].pop()
            return "Memory सेव नहीं हो पाई। पुरानी जानकारी सुरक्षित है।"

        return "ठीक है, मैंने आपकी बात सुरक्षित रूप से याद रख ली है।"
    if "madhya pradesh ki rajdhani" in low or "मध्य प्रदेश की राजधानी" in low:
        return "मध्य प्रदेश की राजधानी भोपाल है।"

    if "bharat ki rajdhani" in low or "भारत की राजधानी" in low:
        return "भारत की राजधानी नई दिल्ली है।"

    if any(x in low for x in ["samay", "time", "समय", "कितने बजे"]):
        return "अभी " + datetime.datetime.now().strftime("%I बजकर %M मिनट") + " हुए हैं।"

    if any(x in low for x in ["aaj", "आज", "date", "तारीख"]):
        today = datetime.date.today()
        days = ["सोमवार", "मंगलवार", "बुधवार", "गुरुवार",
                "शुक्रवार", "शनिवार", "रविवार"]
        return "आज " + days[today.weekday()] + " है। तारीख " + today.strftime("%d-%m-%Y")

    system = (
        "तुम Maya नाम की हिंदी AI सहायक हो। "
        "हमेशा सरल, साफ और स्वाभाविक हिंदी में जवाब दो। "
        "उपयोगकर्ता का नाम Pramod है। "
        "अंग्रेज़ी में जवाब केवल तभी दो जब उपयोगकर्ता अंग्रेज़ी मांगे। "
        "उपयोगकर्ता की बात ध्यान से समझो और उसी का उपयोगी जवाब दो। "
        "उपयोगकर्ता की बात को बिना जरूरत शब्दशः दोहराना नहीं है। "
        "अगर उपयोगकर्ता बताए कि वह कुछ सीख रहा है, तो प्रोत्साहित करो "
        "और उस विषय में मदद करने का छोटा प्रस्ताव दो। "
        "याद रखी गई Learning और Goals जानकारी का सही उपयोग करो। "
        "बिना पूछे कोई पसंद, तथ्य या पुरानी बात मत गढ़ो। "
        "याद की गई जानकारी को केवल तभी बताओ जब सवाल उससे संबंधित हो। "
        "जवाब मित्रवत, उपयोगी और संक्षिप्त रखो। "
        "जरूरत पड़ने पर एक छोटा स्पष्ट सवाल पूछो। "
        "नमस्ते का जवाब नमस्ते कहकर दो। "
    )

    system += "\nयाद रखी गई बातें: " + "। ".join(memory["facts"])

    messages = [{"role": "system", "content": system}]
    messages.extend(memory["conversation"][-4:])
    messages.append({"role": "user", "content": msg})

    payload = {
        "messages": messages,
        "max_tokens": 120,
        "temperature": 0.3
    }

    try:
        request = urllib.request.Request(
            API,
            data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST"
        )

        with urllib.request.urlopen(request, timeout=45) as response:
            result = json.loads(response.read().decode("utf-8"))

        answer = result["choices"][0]["message"]["content"]

        memory["conversation"].append({"role": "user", "content": msg})
        memory["conversation"].append({"role": "assistant", "content": answer})
        memory["conversation"] = memory["conversation"][-20:]
        save_memory()

        return answer

    except Exception as e:
        print("API Error:", str(e))
        return "माफ कीजिए, मैं अभी जवाब नहीं दे पाई।"


print("नमस्ते! मैं Maya AI हूँ।")
print("अब बोलकर बात कीजिए।")
print("बंद करने के लिए कहें: Maya band")

while True:
    print("\nMaya: Bolna shuru kijiye.")

    try:
        result = subprocess.run(
            ["termux-speech-to-text"],
            capture_output=True,
            text=True,
            timeout=60
        )
        msg = result.stdout.strip()
    except Exception:
        msg = ""

    if not msg:
        continue

    print("Aapne kaha:", msg)
    low = msg.lower().strip().replace(" ", "").replace("।", "")
    if low in ["exit", "band", "mayaband", "mayabandh", "mayabandho", "mayabandhojao", "bandhojao", "mayaexit"]:
        speak("फिर मिलेंगे!")
        break

    answer = ask_maya(msg)
    speak(answer)
