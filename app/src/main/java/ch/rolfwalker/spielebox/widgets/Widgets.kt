package ch.rolfwalker.spielebox.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ch.rolfwalker.spielebox.MainActivity
import ch.rolfwalker.spielebox.WidgetSnapshot
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.Theme
import java.time.LocalDate

// MARK: - Bausteine

private val SMALL = DpSize(120.dp, 120.dp)
private val MEDIUM = DpSize(250.dp, 120.dp)
private val LARGE = DpSize(250.dp, 260.dp)

private val dailyColors = listOf(Color(0.58f, 0.33f, 0.95f), Color(0.96f, 0.30f, 0.62f))
private val mint = Color(0.10f, 0.72f, 0.55f)

/** Hintergrund wie `systemBackground`, hell und dunkel. */
private val paper = ColorProvider(day = Color.White, night = Color(0xFF1C1C1E))
private val ink = ColorProvider(day = Theme.Dyn.ink.resolve(false), night = Theme.Dyn.ink.resolve(true))
private val secondary = ColorProvider(
    day = Theme.Dyn.ink.resolve(false).copy(alpha = 0.6f), night = Theme.Dyn.ink.resolve(true).copy(alpha = 0.6f),
)

private fun fixed(c: Color) = ColorProvider(c)

/** Öffnet die App mit einer Verknüpfung `spielebox://…`. */
private fun open(context: Context, url: String) = actionStartActivity(
    Intent(Intent.ACTION_VIEW, Uri.parse(url), context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
)

private fun style(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: ColorProvider = ink) =
    TextStyle(fontSize = size, fontWeight = weight, color = color)

/** Verlauf über die ganze Fläche (wie `widgetBackground([...])`). */
@Composable
private fun GradientBackground(colors: List<Color>, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(22.dp)
            .background(ImageProvider(WidgetGraphics.gradient(colors)), ContentScale.FillBounds),
    ) { content() }
}

/** Papier mit leichtem Farbverlauf (wie `paperBackground(tint:)`). */
@Composable
private fun PaperBackground(tint: Color, content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(22.dp).background(paper)) {
        Image(
            ImageProvider(WidgetGraphics.gradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.04f)))),
            contentDescription = null, modifier = GlanceModifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
        )
        content()
    }
}

@Composable
private fun Icon(context: Context, vector: androidx.compose.ui.graphics.vector.ImageVector, dp: Float, color: Color) {
    Image(ImageProvider(WidgetGraphics.icon(context, vector, dp, color)), contentDescription = null, modifier = GlanceModifier.size(dp.dp))
}

@Composable
private fun Badge(context: Context, kind: GameKind, dp: Float, dot: Boolean = false) {
    Image(ImageProvider(WidgetGraphics.badge(context, kind, dp, dot)), contentDescription = kind.title, modifier = GlanceModifier.size(dp.dp))
}

private fun streakText(streak: Int) = if (streak == 0) "Serie starten" else "$streak ${if (streak == 1) "Tag" else "Tage"} in Folge"

@Composable
private fun StreakLabel(context: Context, streak: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(context, Icons.Rounded.LocalFireDepartment, 13f, Color.White.copy(alpha = 0.95f))
        Spacer(GlanceModifier.width(4.dp))
        Text(streakText(streak), style = style(12.sp, FontWeight.Bold, fixed(Color.White.copy(alpha = 0.95f))), maxLines = 1)
    }
}

// MARK: - Tagesrätsel

/** Sudoku, Nonogramm und Puzzle des Tages und die Serie. */
class DailyWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { DailyContent(context, WidgetSnapshot.load(context)) }
    }
}

@Composable
private fun DailyContent(context: Context, snap: WidgetSnapshot) {
    val today = LocalDate.now()
    val done = snap.doneToday(today)
    val streak = snap.streak(today)
    val allDone = GameKind.dailies.all { it in done }
    val medium = LocalSize.current.width >= MEDIUM.width
    GradientBackground(dailyColors) {
        if (medium) {
            Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tagesrätsel", style = style(17.sp, FontWeight.Bold, fixed(Color.White)), modifier = GlanceModifier.defaultWeight())
                    StreakLabel(context, streak)
                }
                Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxSize()) {
                    GameKind.dailies.forEachIndexed { i, kind ->
                        if (i > 0) Spacer(GlanceModifier.width(8.dp))
                        val isDone = kind in done
                        Column(
                            GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(16.dp)
                                .background(Color.White.copy(alpha = if (isDone) 0.92f else 0.18f))
                                .clickable(open(context, kind.dailyUrl)),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val fg = if (isDone) kind.color else Color.White
                            Icon(context, if (isDone) Icons.Rounded.Verified else kind.icon, 24f, fg)
                            Spacer(GlanceModifier.height(4.dp))
                            Text(kind.shortTitle, style = style(12.sp, FontWeight.Bold, fixed(fg)), maxLines = 1)
                            Text(
                                if (isDone) "Geschafft" else "Offen",
                                style = style(11.sp, FontWeight.Medium, fixed(if (isDone) kind.color.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.8f))),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        } else {
            Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
                Text(if (allDone) "Alles geschafft!" else "Tagesrätsel", style = style(17.sp, FontWeight.Bold, fixed(Color.White)), maxLines = 1)
                Spacer(GlanceModifier.height(6.dp))
                for (kind in GameKind.dailies) {
                    val isDone = kind in done
                    Row(
                        GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(open(context, kind.dailyUrl)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            context, if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, 16f,
                            Color.White.copy(alpha = if (isDone) 1f else 0.7f),
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(kind.shortTitle, style = style(15.sp, FontWeight.Medium, fixed(Color.White)), maxLines = 1)
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                StreakLabel(context, streak)
            }
        }
    }
}

// MARK: - Weiterspielen

/** Das zuletzt gespielte Spiel, mit einem Tipp geht es weiter. */
class ResumeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { ResumeContent(context, WidgetSnapshot.load(context).resume) }
    }
}

@Composable
private fun ResumeContent(context: Context, items: List<ResumeEntry>) {
    val medium = LocalSize.current.width >= MEDIUM.width
    val first = items.firstOrNull()
    val firstKind = first?.gameKind
    if (first == null || firstKind == null) {
        PaperBackground(mint) {
            Column(GlanceModifier.fillMaxSize().padding(14.dp).clickable(open(context, "spielebox://home"))) {
                Icon(context, Icons.Rounded.SportsEsports, 28f, mint)
                Spacer(GlanceModifier.height(6.dp))
                Text("Kein Spiel offen", style = style(17.sp, FontWeight.Bold), maxLines = 1)
                Text("Tippe, um ein neues Spiel zu starten.", style = style(12.sp, color = secondary), maxLines = 2)
            }
        }
        return
    }
    if (!medium) {
        PaperBackground(firstKind.color) {
            Column(GlanceModifier.fillMaxSize().padding(14.dp).clickable(open(context, firstKind.resumeUrl))) {
                Badge(context, firstKind, 40f)
                Spacer(GlanceModifier.defaultWeight())
                Text(first.title, style = style(16.sp, FontWeight.Bold), maxLines = 2)
                Text(first.detail, style = style(12.sp, color = secondary), maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(context, Icons.Rounded.PlayArrow, 13f, firstKind.color)
                    Spacer(GlanceModifier.width(3.dp))
                    Text(Format.time(first.elapsed), style = style(12.sp, FontWeight.Bold, fixed(firstKind.color)), maxLines = 1)
                }
            }
        }
    } else {
        PaperBackground(firstKind.color) {
            Column(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text("WEITERSPIELEN", style = style(12.sp, FontWeight.Bold, secondary), maxLines = 1)
                for (e in items.take(3)) {
                    val kind = e.gameKind ?: continue
                    Spacer(GlanceModifier.height(6.dp))
                    Row(
                        GlanceModifier.fillMaxWidth().clickable(open(context, kind.resumeUrl)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Badge(context, kind, 32f)
                        Spacer(GlanceModifier.width(10.dp))
                        Column(GlanceModifier.defaultWeight()) {
                            Text(e.title, style = style(14.sp, FontWeight.Bold), maxLines = 1)
                            Text("${Format.time(e.elapsed)} · ${e.detail}", style = style(12.sp, color = secondary), maxLines = 1)
                        }
                        Image(
                            ImageProvider(WidgetGraphics.circleIcon(context, Icons.Rounded.PlayArrow, 24f, kind.color)),
                            contentDescription = "Weiterspielen", modifier = GlanceModifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

// MARK: - Schnellstart

/** Alle acht Spiele mit einem Tipp starten. Angefangene Spiele werden fortgesetzt. */
class QuickStartWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { QuickStartContent(context, WidgetSnapshot.load(context)) }
    }
}

@Composable
private fun QuickStartContent(context: Context, snap: WidgetSnapshot) {
    val large = LocalSize.current.height >= LARGE.height
    val openKinds = snap.resume.mapNotNull { it.gameKind }.toSet()
    val kinds = GameKind.entries
    PaperBackground(GameKind.PUZZLE.color) {
        Column(GlanceModifier.fillMaxSize().padding(12.dp)) {
            if (large) {
                Text("Spielebox", style = style(20.sp, FontWeight.Bold, fixed(GameKind.PUZZLE.color)), maxLines = 1)
                Spacer(GlanceModifier.height(8.dp))
                for (row in kinds.chunked(2)) {
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        row.forEachIndexed { i, kind ->
                            if (i > 0) Spacer(GlanceModifier.width(8.dp))
                            val isOpen = kind in openKinds
                            Row(
                                GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(16.dp)
                                    .background(kind.color.copy(alpha = 0.12f)).padding(horizontal = 10.dp)
                                    .clickable(open(context, kind.url)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Badge(context, kind, 36f)
                                Spacer(GlanceModifier.width(10.dp))
                                Column(GlanceModifier.defaultWeight()) {
                                    Text(kind.title, style = style(14.sp, FontWeight.Bold), maxLines = 1)
                                    Text(
                                        if (isOpen) "Weiterspielen" else "Neues Spiel",
                                        style = style(12.sp, color = if (isOpen) fixed(kind.color) else secondary), maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(GlanceModifier.height(8.dp))
                }
            } else {
                for (row in kinds.chunked(4)) {
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        for (kind in row) {
                            Column(
                                GlanceModifier.defaultWeight().fillMaxHeight().clickable(open(context, kind.url)),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Badge(context, kind, 36f, dot = kind in openKinds)
                                Spacer(GlanceModifier.height(3.dp))
                                Text(
                                    kind.shortTitle, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Empfänger

class DailyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyWidget()
}

class ResumeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ResumeWidget()
}

class QuickStartWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickStartWidget()
}
