package ru.gorodskie.istorii

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun launchExternal(context: Context, intent: Intent, fallback: String) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, fallback, Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, fallback, Toast.LENGTH_LONG).show()
    }
}

fun mailIntent(email: String, subject: String, body: String): Intent {
    val uri = Uri.parse("mailto:" + Uri.encode(email, "@") + "?subject=" +
        Uri.encode(subject) + "&body=" + Uri.encode(body))
    return Intent(Intent.ACTION_SENDTO, uri)
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, body)
}

fun composeMail(context: Context, email: String, subject: String, body: String) {
    launchExternal(context, mailIntent(email, subject, body),
        "Не удалось открыть почту. Можно написать на " + email)
}

fun openWeb(context: Context, url: String) {
    if (url.startsWith("https://"))
        launchExternal(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Не удалось открыть ссылку")
}

@Composable
fun WebLink(title: String, url: String) {
    val context = LocalContext.current
    if (url.startsWith("https://")) {
        TextButton(onClick = {
            openWeb(context, url)
        }, contentPadding = PaddingValues(vertical = 6.dp)) {
            Text(title, fontFamily = Golos)
        }
    }
}

@Composable
fun PickActions(point: GeoPoint, onAccept: () -> Unit) {
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Передвиньте карту под меткой", fontFamily = Oswald, fontSize = 19.sp)
            Text(point.label(), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SignalButton("Далее", onAccept)
    }
}

@Composable
fun Suggestion(point: GeoPoint, model: WalkViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val email = stringResource(R.string.editor_email)
    val title = model.draftTitle.trim()
    val note = model.draftNote.trim()
    val source = model.draftSource.trim()
    val valid = title.isNotEmpty() && note.isNotEmpty()
    val body = "Санкт-Петербург · " + title + "\nКоординаты " + point.label() +
        "\n\n" + note + if (source.isEmpty()) "" else "\n\nИсточник — " + source
    PageBar("Предложить место", onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("САНКТ-ПЕТЕРБУРГ", color = MaterialTheme.colorScheme.primary, fontFamily = Oswald, fontSize = 21.sp)
        Text(point.label())
        OutlinedTextField(model.draftTitle, { model.draftTitle = it.take(100) },
            Modifier.fillMaxWidth(), singleLine = true, label = { Text("Название места") })
        OutlinedTextField(model.draftNote, { model.draftNote = it.take(1000) },
            Modifier.fillMaxWidth(), minLines = 4, maxLines = 8, label = { Text("Что здесь произошло?") })
        OutlinedTextField(model.draftSource, { model.draftSource = it.take(300) },
            Modifier.fillMaxWidth(), label = { Text("Источник, если есть") })
        Text("Редакция проверит историю перед публикацией. Почтовое приложение откроет черновик для " +
            email + ". После отправки редакция увидит ваш адрес и текст письма.",
            fontSize = 14.sp, lineHeight = 20.sp)
        SignalButton("Открыть почту", {
            composeMail(context, email, "Предложение места — " + title, body)
        }, Modifier.fillMaxWidth(), enabled = valid)
        OutlinedButton(onClick = {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Предложить место", email + "\n\n" + body))
            if (android.os.Build.VERSION.SDK_INT < 33)
                Toast.makeText(context, "Заявка скопирована", Toast.LENGTH_SHORT).show()
        }, modifier = Modifier.fillMaxWidth(), enabled = valid, shape = Corner) { Text("Скопировать заявку") }
    }
}

@Composable
fun About(onBack: () -> Unit) {
    PageBar("О прогулке", onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ОТ ДВОРЦОВОЙ ДО ИСААКИЕВСКОЙ", fontFamily = Oswald, fontSize = 28.sp, lineHeight = 34.sp)
        Text("Нажмите на номер истории или откройте список слева вверху. Кнопка «Город» отдаляет карту, а «Все» возвращает к пяти историям. Лупа открывает поиск по Петербургу.")
        Text("Чтобы предложить точку, задержите палец на карте или нажмите «Предложить». Найдите улицу или станцию метро и подвиньте карту так, чтобы метка оказалась точно над нужным местом.")
        Text("Карта Петербурга, поиск и пять историй работают без сети. Сведения о домах и улицах могут быть неполными. Ссылки на фотографии и источники открываются в браузере.")
        Text("Рассказы озвучены нейросетью Piper. Голос «Дмитрий» синтезирован заранее, пять записей входят в приложение.")
        HorizontalDivider()
        Text("ВАШИ ДАННЫЕ", fontFamily = Oswald, fontSize = 21.sp)
        Text("Избранное и позиция прослушивания хранятся на устройстве. Приложение не определяет ваше местоположение. Вы сами выбираете точку и решаете, отправлять ли письмо.")
        Text("Редакция · " + stringResource(R.string.editor_email))
        HorizontalDivider()
        WebLink("© Участники OpenStreetMap · ODbL", "https://www.openstreetmap.org/copyright?locale=ru")
        WebLink("Данные Петербурга · OSMLab · 14.12.2026", "https://www.osmlab.ru/")
        Text("Шрифты Golos Text и Oswald распространяются по лицензии SIL Open Font License 1.1.", fontSize = 14.sp)
        WebLink("Лицензия шрифтов", "https://openfontlicense.org/open-font-license-official-text/")
    }
}
