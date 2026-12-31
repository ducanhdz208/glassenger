package io.github.ducanhdz208.glassenger.core

// What the emoji that people use most are looked for by, in English and Vietnamese: "emoji|words, words|từ, từ".
// The order counts: of two that fit equally well, the one further up comes first.

internal object EmojiWords {
    val feelings = """
😂|joy, tears of joy, laugh, lol, haha, funny, lmao|cười, cười ra nước mắt, haha, buồn cười, cười chảy nước mắt
❤️|heart, red heart, love|tim, trái tim, tim đỏ, yêu, thương
🤣|rofl, rolling on the floor laughing, lol, haha, hilarious|cười, cười lăn lộn, cười bò, cười xỉu, haha
👍|thumbs up, like, ok, yes, good, agree, +1|thích, like, đồng ý, được, tốt, ok, ngón cái
😭|sob, loudly crying, cry, tears, sad|khóc, khóc to, khóc nức nở, huhu, buồn
🥰|smiling face with hearts, love, adore, in love|yêu, thương, dễ thương, hạnh phúc, mặt tim
😍|heart eyes, love, crush, beautiful|mắt tim, yêu, thích quá, mê, đẹp
😊|blush, smile, happy, pleased|cười, mỉm cười, vui, ngại, đỏ mặt, hạnh phúc
🙏|pray, please, thank you, thanks, hope, namaste, high five|cầu nguyện, làm ơn, cảm ơn, xin, lạy, chắp tay
😘|kiss, blowing a kiss, love|hôn, hôn gió, thơm, yêu
😅|sweat smile, nervous, phew, awkward laugh|cười, cười trừ, toát mồ hôi, ngại, hú hồn
😁|grin, beaming, smile, teeth|cười, cười tươi, nhe răng, vui, hihi
🔥|fire, hot, lit, flame|lửa, cháy, nóng, đỉnh
😆|laughing, haha, xd, squinting laugh|cười, haha, cười tít mắt, buồn cười
😄|smile, happy, laugh|cười, vui, cười tươi, mặt cười
😃|smiley, happy, joy, smile|cười, vui, mặt cười, hớn hở
😀|grinning, happy, smile|cười, vui, mặt cười
🥺|pleading face, puppy eyes, please, beg|năn nỉ, cầu xin, tội nghiệp, rưng rưng, xin mà
😢|cry, sad, tear|khóc, buồn, nước mắt, rơi lệ, huhu
🤔|thinking, hmm, wonder|suy nghĩ, nghĩ, đăm chiêu, để xem, hừm
🙄|eye roll, rolling eyes, whatever|đảo mắt, liếc, chán, khinh, lườm
😉|wink|nháy mắt, nhá
🙂|slight smile, smile|mỉm cười, cười nhẹ, cười, cười mỉm
😎|cool, sunglasses, swag|ngầu, kính râm, chất, ngon
💕|two hearts, love|hai tim, tim, yêu, thương
✨|sparkles, shiny, magic, clean, stars|lấp lánh, lung linh, sao, tinh tú, mới
🎉|party popper, celebrate, congrats, congratulations, tada, hooray|chúc mừng, tiệc, pháo giấy, ăn mừng, hoan hô
👏|clap, applause, bravo, well done|vỗ tay, hoan hô, giỏi, tuyệt
💪|muscle, biceps, strong, flex, gym|cơ bắp, khỏe, mạnh, cố lên, gym
👌|ok hand, okay, perfect|ok, được, chuẩn, hoàn hảo, tuyệt
💯|hundred, 100, perfect, agree, score|một trăm, 100, chuẩn, đúng, điểm mười, tuyệt đối
😔|pensive, sad, sorry, disappointed|buồn, rầu, thất vọng, ủ rũ
😌|relieved, calm, content|nhẹ nhõm, yên tâm, thư thái, thỏa mãn
😏|smirk, smug, sly|cười đểu, nhếch mép, gian, đắc ý
😒|unamused, annoyed, meh, side eye|khó chịu, chán, hờn, liếc, không vui
😩|weary, tired, frustrated|mệt, rã rời, chán, kiệt sức, oải
😫|tired face, exhausted|mệt, mệt mỏi, đuối, kiệt sức
😤|triumph, huff, angry, proud|bực, hừ, tức, phì phò, quyết tâm
😠|angry, mad|giận, tức giận, cáu, bực
😡|rage, pouting, furious, angry|phẫn nộ, giận dữ, điên tiết, đỏ mặt tức giận, giận
🤬|swearing, cursing, symbols on mouth|chửi, chửi thề, nói bậy, tức điên
😮|open mouth, wow, surprised|ngạc nhiên, há hốc, ồ, wow, bất ngờ
😲|astonished, shocked, omg|sửng sốt, kinh ngạc, choáng, sốc
😯|hushed, surprised|ngạc nhiên, ơ, bất ngờ
😱|scream, fear, scared, horror, omg|hét, sợ hãi, kinh hoàng, hết hồn, á
😳|flushed, embarrassed, blush|đỏ mặt, ngượng, xấu hổ, bối rối
😴|sleeping, zzz, sleep|ngủ, buồn ngủ, ngủ ngon, khò khò
😪|sleepy|buồn ngủ, ngái ngủ, ngủ gật
🥱|yawn, yawning, bored, tired|ngáp, buồn ngủ, chán
🤤|drooling, yummy, hungry|chảy nước miếng, thèm, nhỏ dãi, đói
😋|yum, delicious, tasty, tongue|ngon, ngon quá, thèm ăn, lè lưỡi
😜|winking tongue, joke, silly|lè lưỡi, nháy mắt, trêu, đùa, nghịch
😝|squinting tongue|lè lưỡi, trêu, nghịch
😛|tongue|lè lưỡi, lêu lêu
🤪|zany, crazy, goofy|điên, khùng, tưng tửng, ngáo
😇|angel, halo, innocent|thiên thần, ngoan, vô tội, hiền
🤗|hug, hugging|ôm, ôm một cái, vỗ về
🤭|hand over mouth, oops, giggle|che miệng, cười khúc khích, hihi, ơ kìa
🫢|open eyes hand over mouth, gasp|che miệng, sốc, trời ơi
🤫|shush, quiet, secret|suỵt, im lặng, bí mật, giữ kín
🤐|zipper mouth, secret, sealed|khóa miệng, im, kín miệng, bí mật
🤨|raised eyebrow, doubt, suspicious|nhướng mày, nghi ngờ, hả, gì cơ
😐|neutral face, meh|mặt đơ, bình thường, không cảm xúc, ờ
😑|expressionless|cạn lời, mặt đơ, chán
😶|no mouth, speechless|câm nín, không nói nên lời, cạn lời
🫥|dotted line face, invisible|tàng hình, mờ nhạt, biến mất
😶‍🌫️|face in clouds, foggy, confused|mơ màng, lơ mơ, trên mây
😮‍💨|exhale, sigh, relief|thở dài, thở phào, haiz
😬|grimace, awkward, yikes|nhăn mặt, ngại, toang, khó xử
🤥|lying, liar, pinocchio|nói dối, xạo, điêu
😓|downcast sweat|mồ hôi, ngượng, chán nản
😥|sad but relieved|buồn, lo, hú hồn
😰|anxious, cold sweat|lo lắng, sợ, toát mồ hôi lạnh
😨|fearful, scared|sợ, sợ hãi, hoảng
😧|anguished|khổ sở, hoảng hốt
😦|frowning open mouth|ngỡ ngàng, buồn
😟|worried|lo, lo lắng, băn khoăn
😕|confused|bối rối, phân vân, khó hiểu
🫤|diagonal mouth, unsure, meh|méo miệng, lưỡng lự, sao cũng được
🙁|slight frown, sad|buồn, không vui
☹️|frown, sad|buồn, mặt buồn
😣|persevere|chịu đựng, cố gắng, khổ
😖|confounded|khổ sở, nhăn nhó
😞|disappointed, sad|thất vọng, buồn, chán nản
😿|crying cat|mèo khóc, buồn
🥲|smiling tear, happy tears|cười ra nước mắt, vừa cười vừa khóc, cảm động, gượng cười
🥹|holding back tears, touched|rưng rưng, cảm động, nghẹn ngào, sắp khóc
😗|kissing|hôn, chu mỏ
😙|kissing smiling eyes|hôn, huýt sáo
😚|kissing closed eyes|hôn, thơm
☺️|smiling face, blush|mỉm cười, ngại, hiền
🙃|upside down, sarcasm, silly|lộn ngược, mỉa mai, cạn lời
🫠|melting, hot, embarrassed|tan chảy, nóng quá, ngượng chín
🤩|star struck, wow, excited|mắt sao, phấn khích, hâm mộ, đỉnh quá
🥳|partying, celebrate, birthday|tiệc tùng, ăn mừng, sinh nhật, quẩy
🤓|nerd, glasses|mọt sách, kính, thông thái, học
🧐|monocle, inspect|soi, kính lúp, xem xét
🥸|disguise, incognito|cải trang, giả dạng
🤯|exploding head, mind blown|nổ não, choáng, sốc, không thể tin
🥵|hot face, heat, sweating|nóng, nóng quá, đổ mồ hôi
🥶|cold face, freezing|lạnh, rét, đóng băng, buốt
🥴|woozy, drunk, dizzy|say, say xỉn, choáng váng, phê
😵|dizzy, knocked out|choáng, xỉu, ngất
😵‍💫|spiral eyes, dizzy, hypnotized|chóng mặt, hoa mắt, quay cuồng
🤢|nauseated, sick, gross|buồn nôn, ghê, ốm
🤮|vomiting, throw up, puke|nôn, ói, kinh tởm, ghê
🤧|sneeze, sick, cold|hắt xì, sổ mũi, cảm
😷|mask, sick, doctor|khẩu trang, ốm, bệnh, cách ly
🤒|thermometer, fever, sick|sốt, ốm, bệnh, nhiệt kế
🤕|bandage, hurt, injured|đau, bị thương, băng đầu
🤑|money mouth, rich|tiền, mê tiền, giàu
🤠|cowboy|cao bồi, mũ
😈|smiling devil, horns, evil|quỷ, ác quỷ, tinh quái, nham hiểm
👿|angry devil, imp|quỷ giận, ác, ma quỷ
💀|skull, dead, dying of laughter|đầu lâu, chết, chết cười, toang
☠️|skull and crossbones, danger, poison|đầu lâu xương chéo, nguy hiểm, độc
💩|poop, shit|cứt, phân, ị
🤡|clown|hề, chú hề, làm trò
👻|ghost, boo, halloween|ma, con ma, hù
👽|alien, ufo|người ngoài hành tinh
👾|alien monster, game|quái vật, trò chơi
🤖|robot, bot|rô bốt, người máy
🎃|jack o lantern, pumpkin, halloween|bí ngô, halloween
😺|smiling cat|mèo cười
😻|heart eyes cat|mèo yêu, mèo mắt tim
🙈|see no evil, monkey, shy|khỉ che mắt, ngại, không dám nhìn
🙉|hear no evil, monkey|khỉ bịt tai, không nghe
🙊|speak no evil, monkey|khỉ bịt miệng, lỡ lời, không nói
💔|broken heart, heartbreak|tim vỡ, tan vỡ, thất tình, đau lòng
🩷|pink heart|tim hồng, hồng
🧡|orange heart|tim cam, cam
💛|yellow heart|tim vàng, vàng
💚|green heart|tim xanh lá, xanh lá
💙|blue heart|tim xanh dương, xanh
🩵|light blue heart|tim xanh nhạt, xanh da trời
💜|purple heart|tim tím, tím
🤎|brown heart|tim nâu, nâu
🖤|black heart|tim đen, đen
🩶|grey heart, gray heart|tim xám, xám
🤍|white heart|tim trắng, trắng
💖|sparkling heart, love|tim lấp lánh, tim, yêu
💗|growing heart|tim lớn dần, tim, thương
💓|beating heart|tim đập, rung động, tim
💞|revolving hearts|tim xoay, hai tim, yêu
💘|heart with arrow, cupid|tim mũi tên, trúng tiếng sét, yêu
💝|heart with ribbon, gift|tim nơ, quà, yêu
💟|heart decoration|tim, hình tim
❣️|heart exclamation|tim chấm than, tim
❤️‍🔥|heart on fire, passion|tim cháy, rực lửa, đam mê, yêu cuồng nhiệt
❤️‍🩹|mending heart, healing|tim băng bó, chữa lành, hàn gắn
💋|kiss mark, lips, kiss|nụ hôn, môi, son
💌|love letter|thư tình, thư
💐|bouquet, flowers|bó hoa, hoa, tặng hoa
🌹|rose, flower|hoa hồng, hoa
💢|anger|giận, bực, gân
💥|boom, collision, explosion|nổ, bùm, va chạm
💫|dizzy, shooting star|choáng, sao xẹt
💦|sweat droplets, splash, water|giọt nước, mồ hôi, té nước
💨|dash, wind, fast|gió, chạy nhanh, khói, biến
🕳️|hole|lỗ, hố
💬|speech balloon, chat, message, comment|bong bóng thoại, chat, tin nhắn, bình luận
💭|thought balloon, thinking|suy nghĩ, mơ tưởng
🗯️|angry speech|nói giận, quát
💤|zzz, sleep|ngủ, zzz, buồn ngủ
"""

    val people = """
👋|wave, hello, hi, bye|vẫy tay, chào, xin chào, tạm biệt, hello
🤚|raised back of hand|mu bàn tay, giơ tay
✋|raised hand, stop, high five|giơ tay, dừng lại, đập tay
🖖|vulcan salute, spock|chào vulcan
🫱|rightwards hand|tay phải
🫲|leftwards hand|tay trái
🤌|pinched fingers, italian|chụm tay, gì đây
🤏|pinching hand, small, tiny|bé xíu, tí tẹo, nhỏ
✌️|victory, peace, v sign|chữ v, hai ngón, hòa bình, chiến thắng
🤞|crossed fingers, luck|bắt chéo ngón tay, may mắn, hy vọng
🫰|finger heart, snap, money|bắn tim, tim ngón tay, tiền
🤟|love you gesture|yêu bạn, i love you
🤘|horns, rock on|rock, quẩy
🤙|call me, shaka, hang loose|gọi cho tôi, alo, điện thoại
👈|point left|chỉ trái, bên trái
👉|point right|chỉ phải, bên phải
👆|point up|chỉ lên, ở trên
👇|point down|chỉ xuống, ở dưới
☝️|index up|một ngón, chỉ lên trời, lưu ý
🫵|pointing at you|chỉ vào bạn, chính bạn
🖕|middle finger|ngón giữa, ngón thối
👎|thumbs down, dislike, no, bad, -1|không thích, dở, tệ, chê, phản đối
✊|raised fist, power|nắm đấm, đoàn kết, cố lên
👊|fist bump, punch|đấm, cụng tay
🤛|left fist|đấm trái, cụng tay
🤜|right fist|đấm phải, cụng tay
🙌|raising hands, hooray, praise|giơ hai tay, tuyệt vời, hoan hô, yeah
🫶|heart hands, love|tay hình tim, thả tim, yêu
👐|open hands|xòe tay, mở tay
🤲|palms up|ngửa tay, xin
🤝|handshake, deal|bắt tay, thỏa thuận, chốt, hợp tác
✍️|writing hand|viết, ghi chép, ký
💅|nail polish, sassy|sơn móng tay, làm móng, sang chảnh
🤳|selfie|tự sướng, chụp ảnh
🦵|leg|chân, cẳng chân
🦶|foot|bàn chân, đá
👂|ear, listen|tai, nghe
👃|nose, smell|mũi, ngửi
🧠|brain, smart|não, thông minh
👀|eyes, look, see, watching|mắt, nhìn, xem, hóng
👁️|eye|con mắt, mắt
👅|tongue|lưỡi
👄|mouth, lips|miệng, môi
🫦|biting lip|cắn môi, lo, quyến rũ
🦷|tooth|răng
👶|baby|em bé, trẻ sơ sinh
🧒|child|trẻ em, đứa bé
👦|boy|con trai, cậu bé
👧|girl|con gái, cô bé
🧑|person, adult|người, người lớn
👨|man|đàn ông, bố, anh, chú
👩|woman|phụ nữ, mẹ, chị, cô
👴|old man, grandpa|ông, ông già, ông nội
👵|old woman, grandma|bà, bà già, bà nội
🤦|facepalm|bó tay, che mặt, chán, ôi trời
🤷|shrug, dunno, idk|nhún vai, không biết, chịu
🙋|raising hand, me|giơ tay, tôi, em, xung phong
💁|tipping hand, info, sassy|thông tin, tư vấn, mời
🙅|no gesture|không, từ chối, cấm
🙆|ok gesture|đồng ý, được, ok
🙇|bow, sorry|cúi đầu, xin lỗi, cảm tạ
🧎|kneeling|quỳ, quỳ gối
🚶|walking|đi bộ
🏃|running, run|chạy, chạy bộ
💃|dancing woman, dance|nhảy, múa, khiêu vũ
🕺|dancing man, dance|nhảy, quẩy
👯|bunny ears, party, besties|nhảy đôi, bạn thân
🧘|yoga, meditation|thiền, yoga, tĩnh tâm
🛀|bath|tắm, bồn tắm
🛌|in bed, sleep|nằm, đi ngủ
👫|couple, woman and man holding hands|cặp đôi, nắm tay, người yêu
💏|kiss, couple|hôn nhau, cặp đôi
💑|couple with heart|cặp đôi, người yêu, yêu nhau
👪|family|gia đình
👨‍👩‍👦|family man woman boy|gia đình, bố mẹ con
👨‍👩‍👧|family man woman girl|gia đình, bố mẹ con gái
👨‍👩‍👧‍👦|family of four|gia đình bốn người, gia đình
🗣️|speaking head|nói, phát biểu
👤|silhouette, user|người dùng, bóng người
👣|footprints|dấu chân
🫂|people hugging, hug|ôm nhau, an ủi
👮|police officer|công an, cảnh sát
🕵️|detective, spy|thám tử, điều tra
💂|guard|lính gác
👷|construction worker|công nhân, thợ xây
🤴|prince|hoàng tử
👸|princess|công chúa
👰|bride, veil|cô dâu, đám cưới
🤵|groom, tuxedo|chú rể, đám cưới
🤰|pregnant|bầu, có thai, mang thai
🤱|breast feeding|cho con bú, mẹ
👼|baby angel|thiên thần nhỏ
🎅|santa|ông già noel, giáng sinh
🧙|mage, wizard|phù thủy, pháp sư
🧚|fairy|tiên, cô tiên
🧛|vampire|ma cà rồng
🧜|mermaid|nàng tiên cá
🧟|zombie|xác sống, thây ma
🧑‍⚕️|health worker, doctor, nurse|bác sĩ, y tá
🧑‍🎓|student, graduate|học sinh, sinh viên, tốt nghiệp
🧑‍🏫|teacher|giáo viên, thầy, cô giáo
🧑‍🌾|farmer|nông dân
🧑‍🍳|cook, chef|đầu bếp, nấu ăn
🧑‍🔧|mechanic|thợ máy, sửa xe
🧑‍🔬|scientist|nhà khoa học
🧑‍💻|technologist, developer, coder, programmer, laptop|lập trình viên, code, máy tính, làm việc
🧑‍🎤|singer, rockstar|ca sĩ, hát
🧑‍🎨|artist, painter|họa sĩ, vẽ
🧑‍✈️|pilot|phi công
🧑‍🚀|astronaut|phi hành gia
🧑‍🚒|firefighter|lính cứu hỏa, chữa cháy
🧑‍💼|office worker|nhân viên văn phòng, công sở
🧑‍⚖️|judge|thẩm phán, quan tòa
🏊|swimming|bơi, đi bơi
🚴|cycling, biking|đạp xe, xe đạp
🏋️|weight lifting, gym|cử tạ, tập tạ, gym
⛹️|basketball player|chơi bóng rổ
🏄|surfing|lướt sóng
🧗|climbing|leo núi
"""

    val nature = """
🐶|dog face, puppy, dog|chó, cún, cún con
🐱|cat face, kitten, cat|mèo, mèo con, miu
🐭|mouse|chuột
🐹|hamster|chuột hamster
🐰|rabbit, bunny|thỏ
🦊|fox|cáo, hồ ly
🐻|bear|gấu
🐼|panda|gấu trúc
🐨|koala|gấu túi
🐯|tiger face|hổ, cọp
🦁|lion|sư tử
🐮|cow face|bò
🐷|pig face|lợn, heo
🐽|pig nose|mũi lợn
🐸|frog|ếch
🐵|monkey face|khỉ
🐒|monkey|con khỉ
🐔|chicken|gà
🐤|baby chick|gà con
🐣|hatching chick|gà mới nở
🐧|penguin|chim cánh cụt
🐦|bird|chim
🦆|duck|vịt
🦅|eagle|đại bàng
🦉|owl|cú
🐺|wolf|sói
🐗|boar|lợn rừng
🐴|horse face|ngựa
🦄|unicorn|kỳ lân
🐝|bee|ong
🐛|bug, caterpillar|sâu
🦋|butterfly|bướm
🐌|snail|ốc sên, chậm
🐞|ladybug|bọ rùa
🐜|ant|kiến
🦟|mosquito|muỗi
🪳|cockroach|gián
🕷️|spider|nhện
🐢|turtle|rùa
🐍|snake|rắn
🦖|t rex, dinosaur|thằn lằn bạo chúa
🦕|sauropod, dinosaur|thằn lằn cổ dài
🐙|octopus|bạch tuộc
🦑|squid|mực
🦐|shrimp|tôm
🦀|crab|cua
🐠|tropical fish|cá nhiệt đới, cá
🐟|fish|cá
🐡|blowfish|cá nóc
🐬|dolphin|cá heo
🐳|spouting whale|cá voi
🦈|shark|cá mập
🐊|crocodile|cá sấu
🐘|elephant|voi
🦒|giraffe|hươu cao cổ
🦓|zebra|ngựa vằn
🦍|gorilla|khỉ đột
🐃|water buffalo|trâu
🐂|ox|bò đực, sửu
🐄|cow|bò sữa
🐎|horse|ngựa, ngọ
🐖|pig|lợn, heo, hợi
🐑|sheep|cừu
🐐|goat|dê, mùi
🦌|deer|hươu, nai
🐕|dog|chó, tuất
🐈|cat|mèo, mão
🐓|rooster|gà trống, dậu
🕊️|dove, peace|bồ câu, hòa bình
🐇|rabbit|thỏ
🐀|rat|chuột cống, tý
🐿️|chipmunk, squirrel|sóc
🦔|hedgehog|nhím
🦇|bat|dơi
🐉|dragon|rồng, thìn
🐅|tiger|hổ, dần
🐾|paw prints, pet|dấu chân thú, thú cưng
🌵|cactus|xương rồng
🎄|christmas tree|cây thông noel, giáng sinh
🌲|evergreen tree, pine|cây thông
🌳|tree|cây, cây xanh
🌴|palm tree|cây dừa, cọ
🌱|seedling, plant|mầm cây, chồi non
🌿|herb, leaf|lá, thảo mộc
☘️|shamrock|cỏ ba lá
🍀|four leaf clover, luck|cỏ bốn lá, may mắn
🎋|tanabata tree, bamboo|cây ước, tre
🍃|leaves, wind|lá bay, lá
🍂|fallen leaf, autumn|lá rụng, mùa thu
🍁|maple leaf|lá phong, mùa thu
🍄|mushroom|nấm
🌾|rice plant|lúa, bông lúa
🌺|hibiscus|hoa dâm bụt, hoa
🌻|sunflower|hoa hướng dương
🌸|cherry blossom, sakura, flower|hoa anh đào, hoa đào, hoa
🌼|blossom, daisy|hoa cúc, hoa mai, hoa
🌷|tulip|hoa tulip, hoa
🪷|lotus|hoa sen, sen
🥀|wilted flower|hoa héo, tàn
🏵️|rosette|hoa trang trí
💮|white flower|hoa trắng
"""

    val food = """
🍎|red apple, apple|táo, táo đỏ
🍏|green apple|táo xanh
🍊|tangerine, orange|cam, quýt
🍋|lemon|chanh vàng, chanh
🍌|banana|chuối
🍉|watermelon|dưa hấu
🍇|grapes|nho
🍓|strawberry|dâu tây, dâu
🫐|blueberries|việt quất
🍈|melon|dưa lưới
🍒|cherries|anh đào, sơ ri
🍑|peach, butt|đào, quả đào, mông
🥭|mango|xoài
🍍|pineapple|dứa, thơm, khóm
🥥|coconut|dừa
🥝|kiwi|kiwi
🍅|tomato|cà chua
🥑|avocado|bơ, quả bơ
🍆|eggplant, aubergine|cà tím
🌶️|hot pepper, chili|ớt, cay
🌽|corn|ngô, bắp
🥕|carrot|cà rốt
🥒|cucumber|dưa chuột, dưa leo
🥬|leafy green|rau cải, rau
🥦|broccoli|súp lơ, bông cải
🧄|garlic|tỏi
🧅|onion|hành
🥜|peanuts|lạc, đậu phộng
🍞|bread|bánh mì
🥖|baguette|bánh mì que, bánh mì
🥐|croissant|bánh sừng bò
🧀|cheese|phô mai
🥚|egg|trứng
🍳|fried egg, cooking|trứng rán, trứng chiên, nấu ăn
🥞|pancakes|bánh kếp
🥓|bacon|thịt xông khói
🥩|steak, meat|thịt, thịt bò
🍗|poultry leg, drumstick|đùi gà, gà rán
🍖|meat on bone|thịt, xương
🌭|hot dog|xúc xích
🍔|hamburger, burger|bánh mì kẹp, hamburger
🍟|french fries|khoai tây chiên
🍕|pizza|pizza
🥪|sandwich|bánh mì sandwich, bánh mì kẹp
🌮|taco|taco
🥗|salad|rau trộn, sa lát
🍿|popcorn|bỏng ngô, bắp rang
🍱|bento box|cơm hộp
🍘|rice cracker|bánh gạo
🍙|rice ball|cơm nắm
🍚|cooked rice, rice|cơm, gạo
🍛|curry|cà ri
🍜|noodles, ramen, pho|mì, phở, bún, mì tôm
🍝|spaghetti, pasta|mì ý
🍣|sushi|sushi
🍤|fried shrimp|tôm chiên
🥟|dumpling|bánh bao, há cảo, sủi cảo
🍡|dango|bánh trôi, xiên bánh
🥮|moon cake|bánh trung thu
🍲|pot of food, hotpot|lẩu, món hầm, canh
🥘|pan of food|món xào, chảo
🥣|bowl with spoon|cháo, súp
🍦|soft ice cream, ice cream|kem, kem ốc quế
🍧|shaved ice|đá bào, chè
🍨|ice cream|kem
🍩|doughnut, donut|bánh vòng, donut
🍪|cookie|bánh quy
🎂|birthday cake, birthday|bánh sinh nhật, sinh nhật, chúc mừng sinh nhật
🍰|cake, shortcake|bánh kem, bánh ngọt
🧁|cupcake|bánh cupcake
🍫|chocolate|sô cô la
🍬|candy, sweet|kẹo
🍭|lollipop|kẹo mút
🍮|custard, flan|bánh flan, caramen
🍯|honey|mật ong
🍼|baby bottle|bình sữa
🥛|milk|sữa
☕|coffee, tea, hot drink|cà phê, cafe, trà nóng
🫖|teapot|ấm trà
🍵|green tea, tea|trà, chè
🧃|juice box|nước ép, hộp sữa
🥤|soft drink, cup with straw|nước ngọt, ly nước
🧋|bubble tea, boba|trà sữa, trân châu
🍶|sake|rượu sake, rượu
🍺|beer|bia
🍻|cheers, beers|cụng ly, bia, nhậu, zô
🥂|clinking glasses, champagne|cụng ly, sâm panh, chúc mừng
🍷|wine|rượu vang
🥃|whisky|rượu mạnh
🍸|cocktail|cốc tai
🍹|tropical drink|sinh tố, nước trái cây
🍾|champagne bottle|khui rượu, sâm panh
🧊|ice cube|đá, nước đá
🥢|chopsticks|đũa
🍴|fork and knife, eat|dao nĩa, ăn
🥄|spoon|thìa, muỗng
🔪|knife|dao
🍽️|plate, dinner|đĩa, bữa ăn
"""

    val places = """
🌍|globe europe africa, earth, world|trái đất, thế giới
🌏|globe asia|châu á, trái đất
🗾|map of japan|bản đồ nhật
🗺️|world map, map|bản đồ
🧭|compass|la bàn
🏔️|snow mountain|núi tuyết
⛰️|mountain|núi
🌋|volcano|núi lửa
🏖️|beach, umbrella|bãi biển, đi biển
🏝️|island|đảo
🏕️|camping|cắm trại
🏠|house, home|nhà, về nhà
🏡|house with garden|nhà vườn
🏢|office building|văn phòng, công ty, tòa nhà
🏫|school|trường học, trường
🏥|hospital|bệnh viện
🏦|bank|ngân hàng
🏨|hotel|khách sạn
🏪|convenience store|cửa hàng tiện lợi, tạp hóa
🏬|department store|trung tâm thương mại
🏭|factory|nhà máy, xưởng
🏰|castle|lâu đài
💒|wedding chapel|đám cưới, cưới, nhà thờ
⛪|church|nhà thờ
🛕|temple|đền, chùa
🗽|statue of liberty, new york|tượng nữ thần tự do, mỹ
🗼|tokyo tower|tháp tokyo
⛲|fountain|đài phun nước
🌃|night with stars|đêm, trời sao
🌆|city at dusk|thành phố, hoàng hôn
🌇|sunset|hoàng hôn
🌅|sunrise|bình minh
🌄|sunrise over mountains|bình minh trên núi
🌉|bridge at night|cầu
🎡|ferris wheel|vòng quay
🎢|roller coaster|tàu lượn
🚂|locomotive, train|tàu hỏa, xe lửa
🚇|metro, subway|tàu điện ngầm, metro
🚌|bus|xe buýt
🚑|ambulance|xe cứu thương
🚒|fire engine|xe cứu hỏa
🚓|police car|xe cảnh sát, xe công an
🚕|taxi|taxi
🚗|car, automobile|ô tô, xe hơi, xe
🚙|suv|xe địa hình, xe
🚚|truck|xe tải
🛵|scooter, motorbike|xe máy, xe ga
🏍️|motorcycle|mô tô, xe máy
🚲|bicycle, bike|xe đạp
🛴|kick scooter|xe trượt
⛽|fuel pump, gas|xăng, đổ xăng
🚨|police light, siren|đèn báo động, khẩn cấp
🚦|traffic light|đèn giao thông
🚧|construction|công trường, đang sửa
⚓|anchor|mỏ neo
⛵|sailboat|thuyền buồm
🚤|speedboat|ca nô
🚢|ship|tàu thủy, tàu
✈️|airplane, plane, flight, travel|máy bay, bay, du lịch
🛫|departure|cất cánh
🛬|arrival|hạ cánh
🚁|helicopter|trực thăng
🚀|rocket, launch|tên lửa, phóng
🛸|flying saucer, ufo|đĩa bay
🧳|luggage, suitcase|hành lý, va li
⌛|hourglass done|đồng hồ cát, hết giờ
⏳|hourglass, waiting|đồng hồ cát, đang đợi, chờ
⌚|watch|đồng hồ đeo tay
⏰|alarm clock|đồng hồ báo thức, báo thức
⏱️|stopwatch|bấm giờ
🕐|one o'clock, clock, time|một giờ, giờ, đồng hồ
🌑|new moon|trăng non, đêm
🌕|full moon|trăng tròn, rằm
🌙|crescent moon, moon, night|trăng khuyết, trăng, ban đêm, ngủ ngon
🌚|new moon face|mặt trăng đen
🌝|full moon face|mặt trăng cười
🌡️|thermometer|nhiệt kế
☀️|sun, sunny|mặt trời, nắng, trời nắng
🌞|sun with face|ông mặt trời, chào buổi sáng
🪐|ringed planet, saturn|hành tinh, sao thổ
⭐|star|ngôi sao, sao
🌟|glowing star|sao sáng, ngôi sao
🌠|shooting star|sao băng
🌌|milky way|dải ngân hà
☁️|cloud|mây
⛅|sun behind cloud|trời mây, nắng nhẹ
⛈️|thunderstorm|giông, bão
🌧️|rain cloud, rain|mưa, trời mưa
🌨️|snow cloud|tuyết rơi
🌩️|lightning cloud|sấm sét
🌪️|tornado|lốc xoáy, vòi rồng
🌫️|fog|sương mù
🌬️|wind face|gió thổi
🌀|cyclone, typhoon|bão, xoáy
🌈|rainbow|cầu vồng
☂️|umbrella|ô, dù
☔|umbrella with rain|che mưa, mưa, ô
⚡|lightning, high voltage|sét, điện, tia chớp
❄️|snowflake|bông tuyết, tuyết, lạnh
☃️|snowman with snow|người tuyết
⛄|snowman|người tuyết
☄️|comet|sao chổi
💧|droplet, water|giọt nước, nước
🌊|wave, ocean, sea|sóng, biển
"""

    val things = """
🎆|fireworks|pháo hoa
🎇|sparkler|pháo bông
🧨|firecracker|pháo, pháo nổ, tết
🎈|balloon, party|bóng bay, bong bóng
🎊|confetti ball|pháo giấy, chúc mừng
🎎|japanese dolls|búp bê
🧧|red envelope, lucky money|lì xì, bao lì xì, tết
🎀|ribbon, bow|nơ, ruy băng
🎁|gift, present|quà, quà tặng, món quà
🎗️|reminder ribbon|ruy băng
🎟️|admission tickets|vé
🎫|ticket|vé
🎖️|military medal|huân chương
🏆|trophy, winner, champion|cúp, vô địch, giải thưởng
🏅|sports medal|huy chương
🥇|first place, gold medal|huy chương vàng, hạng nhất, giải nhất
🥈|second place, silver medal|huy chương bạc, hạng nhì
🥉|third place, bronze medal|huy chương đồng, hạng ba
⚽|soccer ball, football|bóng đá, đá banh, đá bóng
⚾|baseball|bóng chày
🏀|basketball|bóng rổ
🏐|volleyball|bóng chuyền
🏈|american football|bóng bầu dục
🎾|tennis|quần vợt, tennis
🎳|bowling|bowling
🏓|ping pong|bóng bàn
🏸|badminton|cầu lông
🥊|boxing glove|đấm bốc, quyền anh
🥋|martial arts|võ
🥅|goal net|khung thành
⛳|golf|golf
⛸️|ice skate|trượt băng
🎣|fishing|câu cá
🤿|diving mask|lặn
🎿|skis|trượt tuyết
🎯|bullseye, target, dart|mục tiêu, phi tiêu, trúng đích
🪁|kite|diều, thả diều
🔮|crystal ball, fortune|quả cầu pha lê, bói
🪄|magic wand|đũa phép, ảo thuật
🧿|nazar amulet|bùa hộ mệnh
🎮|video game, gaming, controller|chơi game, trò chơi, tay cầm
🕹️|joystick|cần điều khiển, game
🎰|slot machine|máy đánh bạc
🎲|dice, game|xúc xắc, xí ngầu
🧩|puzzle piece|ghép hình
🧸|teddy bear|gấu bông
♟️|chess pawn|cờ vua
🃏|joker card|lá bài, joker
🀄|mahjong|mạt chược
🎴|flower cards|bài hoa
🎭|performing arts, theater|sân khấu, kịch
🖼️|framed picture|tranh, ảnh
🎨|artist palette, art, paint|vẽ, bảng màu, mỹ thuật
🧵|thread|chỉ
👓|glasses|kính, mắt kính
🕶️|sunglasses|kính râm
🥽|goggles|kính bảo hộ
👔|necktie, shirt|áo sơ mi, cà vạt
👕|t shirt|áo phông, áo thun, áo
👖|jeans, pants|quần bò, quần
🧣|scarf|khăn quàng
🧤|gloves|găng tay
🧥|coat|áo khoác
🧦|socks|tất, vớ
👗|dress|váy, đầm
👘|kimono|kimono
👙|bikini|bikini, đồ bơi
👚|womans clothes|áo nữ
👛|purse|ví
👜|handbag|túi xách
🎒|backpack, school|ba lô, cặp sách
👞|shoe|giày
👟|sneaker, running shoe|giày thể thao
👠|high heel|giày cao gót
👡|sandal|dép, xăng đan
👢|boot|bốt, ủng
👑|crown, king, queen|vương miện, vua, nữ hoàng
👒|womans hat|mũ, nón
🎩|top hat|mũ ảo thuật
🎓|graduation cap|mũ tốt nghiệp, tốt nghiệp
🧢|cap|mũ lưỡi trai
⛑️|rescue helmet|mũ bảo hộ
💄|lipstick|son môi, son, trang điểm
💍|ring, wedding, proposal|nhẫn, cưới, cầu hôn, đính hôn
💎|gem, diamond|kim cương, đá quý
🔇|muted speaker|tắt tiếng, im lặng
🔊|loud speaker|loa to, âm lượng
📢|loudspeaker|loa, thông báo
📣|megaphone|loa cầm tay, cổ vũ
🔔|bell, notification|chuông, thông báo
🔕|bell off|tắt chuông
🎵|musical note, music|nốt nhạc, nhạc, âm nhạc
🎶|musical notes, music, singing|nhạc, hát, giai điệu
🎙️|studio microphone|micro, thu âm
🎤|microphone, karaoke, sing|mic, hát, karaoke
🎧|headphones|tai nghe, nghe nhạc
📻|radio|đài, radio
🎷|saxophone|kèn saxophone
🎸|guitar|đàn guitar, đàn
🎹|piano, keyboard|đàn piano, đàn
🎺|trumpet|kèn
🎻|violin|đàn violin
🥁|drum|trống
📱|mobile phone, phone|điện thoại, di động
📲|phone with arrow|gọi điện, tải về
☎️|telephone|điện thoại bàn
📞|telephone receiver, call|gọi điện, ống nghe, gọi
🔋|battery|pin
🪫|low battery|hết pin, pin yếu
🔌|electric plug|phích cắm, sạc
💻|laptop, computer|máy tính, laptop
🖥️|desktop computer|máy tính bàn
🖨️|printer|máy in
⌨️|keyboard|bàn phím
🖱️|computer mouse|chuột máy tính
💽|minidisc|đĩa
💾|floppy disk, save|lưu, đĩa mềm
💿|cd|đĩa cd
📷|camera|máy ảnh, chụp ảnh
📸|camera with flash|chụp hình, ảnh
📹|video camera|máy quay
🎥|movie camera|quay phim
🎬|clapper board|phim, điện ảnh
📺|television, tv|tivi, truyền hình
🔍|magnifying glass, search|kính lúp, tìm kiếm, tìm
🕯️|candle|nến
💡|light bulb, idea|bóng đèn, ý tưởng
🔦|flashlight|đèn pin
🏮|lantern|đèn lồng
📔|notebook|sổ tay
📕|red book|sách đỏ
📖|open book, read|sách, đọc sách
📚|books, study|sách, học, chồng sách
📝|memo, note, write|ghi chú, viết, bài tập
✏️|pencil|bút chì
✒️|black nib|ngòi bút
🖊️|pen|bút bi, bút
🖍️|crayon|bút sáp màu
📏|ruler|thước kẻ
📐|triangle ruler|ê ke
✂️|scissors|kéo, cắt
📌|pushpin, pin|ghim
📍|round pin, location|vị trí, địa điểm, định vị
📎|paperclip|kẹp giấy
🔗|link|liên kết, đường dẫn
📅|calendar, date|lịch, ngày
📆|tear off calendar|lịch
📈|chart up, growth|biểu đồ tăng, tăng trưởng
📉|chart down|biểu đồ giảm, giảm
📊|bar chart|biểu đồ, thống kê
📋|clipboard|bảng kẹp, danh sách
📁|folder|thư mục
🗑️|wastebasket, trash|thùng rác, xóa
🔒|locked, lock|khóa, đã khóa, bảo mật
🔓|unlocked|mở khóa
🔑|key|chìa khóa, chìa
🔨|hammer|búa
🪓|axe|rìu
⚔️|crossed swords|kiếm, đánh nhau
🔫|water pistol, gun|súng, súng nước
💣|bomb|bom
🛡️|shield|khiên, bảo vệ
🔧|wrench, fix|cờ lê, sửa
🪛|screwdriver|tua vít
⚙️|gear, settings|bánh răng, cài đặt
🧲|magnet|nam châm
🧪|test tube|ống nghiệm, thí nghiệm
🧬|dna|gen, adn
🔬|microscope|kính hiển vi
🔭|telescope|kính thiên văn
💉|syringe, vaccine, injection|tiêm, vắc xin, kim tiêm
🩸|blood drop|máu, giọt máu
💊|pill, medicine|thuốc, viên thuốc, uống thuốc
🩹|bandage|băng cá nhân
🩺|stethoscope|ống nghe, khám bệnh
🚪|door|cửa
🛏️|bed|giường
🛋️|couch|ghế sofa
🪑|chair|ghế
🚽|toilet|bồn cầu, nhà vệ sinh, wc
🚿|shower|vòi sen, tắm
🛁|bathtub|bồn tắm
🪥|toothbrush|bàn chải đánh răng
🧴|lotion|kem dưỡng, chai
🧹|broom|chổi, quét nhà
🧺|basket, laundry|giỏ, giặt đồ
🧻|toilet paper|giấy vệ sinh
🧼|soap|xà phòng, xà bông
🛒|shopping cart|giỏ hàng, mua sắm, đi chợ
🚬|cigarette, smoking|thuốc lá, hút thuốc
⚰️|coffin|quan tài, hòm
🪦|headstone, grave|bia mộ, mộ
🗿|moai, stone face|tượng đá, mặt đá, đơ
💰|money bag|túi tiền, tiền
🪙|coin|đồng xu, xu
💴|yen|tiền yên
💵|dollar|đô la, tiền
💸|money with wings, spend|mất tiền, bay tiền, tiêu tiền
💳|credit card|thẻ, thẻ tín dụng
🧾|receipt|hóa đơn
✉️|envelope, mail|thư, phong bì
📧|email|email, thư điện tử
📩|incoming envelope|thư đến
📦|package, box|hộp, gói hàng, bưu kiện
📮|postbox|hòm thư
📰|newspaper, news|báo, tin tức
💼|briefcase, work|cặp táp, công việc
"""

    val signs = """
✅|check mark button, done, yes, correct|dấu tích, xong, đúng, hoàn thành
✔️|check mark|dấu tích, đúng
☑️|check box|ô đã chọn
❌|cross mark, no, wrong|dấu x, sai, không, hủy
❎|cross button|nút x
⭕|red circle outline|vòng tròn đỏ
🚫|prohibited, forbidden|cấm, không được
⛔|no entry|cấm vào
📵|no phones|cấm điện thoại
🔞|18, adult only|18+, cấm trẻ em
☢️|radioactive|phóng xạ
⚠️|warning, caution|cảnh báo, chú ý, nguy hiểm
🛑|stop sign|dừng lại, biển stop
❓|question mark|dấu hỏi, hỏi, cái gì
❔|white question mark|dấu hỏi
❗|exclamation mark|chấm than, quan trọng
❕|white exclamation|chấm than
‼️|double exclamation|hai chấm than
⁉️|exclamation question|hỏi chấm than, hả
➕|plus|dấu cộng, cộng, thêm
➖|minus|dấu trừ, trừ
✖️|multiply|dấu nhân, nhân
➗|divide|dấu chia, chia
♾️|infinity|vô cực, mãi mãi
💲|dollar sign|ký hiệu đô la
♻️|recycle|tái chế
🔰|japanese beginner|người mới
💠|diamond with dot|hình thoi
🔴|red circle|chấm đỏ, tròn đỏ
🟢|green circle, online|chấm xanh, online
🟡|yellow circle|chấm vàng
🔵|blue circle|chấm xanh dương
⚫|black circle|chấm đen
⚪|white circle|chấm trắng
⬆️|up arrow|mũi tên lên, lên
⬇️|down arrow|mũi tên xuống, xuống
⬅️|left arrow|mũi tên trái
➡️|right arrow|mũi tên phải
🔄|repeat, refresh|làm mới, xoay vòng
🔁|repeat button|lặp lại
🔀|shuffle|trộn bài
▶️|play|phát
⏸️|pause|tạm dừng
⏹️|stop button|dừng
🔜|soon|sắp
🔝|top|đỉnh, top
🆗|ok button|ok
🆕|new button|mới
🆒|cool button|ngầu
🆓|free button|miễn phí
🆘|sos|cứu, khẩn cấp
🏧|atm|cây atm, rút tiền
🚭|no smoking|cấm hút thuốc
♿|wheelchair|xe lăn, khuyết tật
🚻|restroom|nhà vệ sinh
🚹|mens room|nhà vệ sinh nam
🚺|womens room|nhà vệ sinh nữ
♈|aries|bạch dương
♉|taurus|kim ngưu
♊|gemini|song tử
♋|cancer|cự giải
♌|leo|sư tử
♍|virgo|xử nữ
♎|libra|thiên bình
♏|scorpio|bọ cạp, thiên yết
♐|sagittarius|nhân mã
♑|capricorn|ma kết
♒|aquarius|bảo bình
♓|pisces|song ngư
☯️|yin yang|âm dương
✝️|cross|thánh giá
☸️|wheel of dharma|pháp luân, phật
©️|copyright|bản quyền
®️|registered|đã đăng ký
™️|trade mark|nhãn hiệu
#️⃣|hashtag, hash|dấu thăng
0️⃣|zero|số không
1️⃣|one|số một
2️⃣|two|số hai
3️⃣|three|số ba
🏁|chequered flag, finish|cờ đích, cờ ca rô, về đích
🚩|triangular flag, red flag|cờ đỏ, cảnh báo, red flag
🎌|crossed flags|hai lá cờ
🏴|black flag|cờ đen
🏳️|white flag, surrender|cờ trắng, đầu hàng
🏳️‍🌈|rainbow flag, pride, lgbt|cờ lục sắc, cờ cầu vồng, lgbt
🏳️‍⚧️|transgender flag|cờ chuyển giới
🏴‍☠️|pirate flag|cờ hải tặc, cướp biển
🇻🇳|vietnam|việt nam, cờ đỏ sao vàng
🇺🇸|usa, america, united states|mỹ, hoa kỳ
🇬🇧|uk, britain, united kingdom|anh, anh quốc
🇰🇷|korea, south korea|hàn quốc, hàn
🇯🇵|japan|nhật bản, nhật
🇨🇳|china|trung quốc, trung
🇫🇷|france|pháp
🇩🇪|germany|đức
🇹🇭|thailand|thái lan
🇸🇬|singapore|singapore
🇷🇺|russia|nga
🇦🇺|australia|úc
🇨🇦|canada|canada
🇹🇼|taiwan|đài loan
🇭🇰|hong kong|hồng kông
🇱🇦|laos|lào
🇰🇭|cambodia|campuchia
🇮🇳|india|ấn độ
"""

    /** Those of Unicode 16, which an older Java does not know by name. */
    val newest = """
🫩|face with bags under eyes, tired, exhausted|mắt thâm quầng, mất ngủ, mệt
🫆|fingerprint|vân tay
🪾|leafless tree, dead tree|cây trụi lá, cây khô
🫜|root vegetable, beet|củ cải đỏ, củ dền
🪉|harp|đàn hạc
🪏|shovel|xẻng
🫟|splatter|vết bắn, vệt sơn
"""
}
