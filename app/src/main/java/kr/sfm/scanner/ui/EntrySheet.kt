package kr.sfm.scanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kr.sfm.scanner.AppState
import kr.sfm.scanner.EntryDraft
import kr.sfm.scanner.data.InputMethod
import kr.sfm.scanner.domain.EpmaCode

private val REASONS = listOf("바코드 없음(수기)", "바코드 손상", "기타")

/** 직접 입력 / 글자 읽기 확인 / 기록 수정 */
@Composable
fun EntrySheet(app: AppState, draft: EntryDraft) {
    val s = app.session ?: return
    var code by remember(draft) { mutableStateOf(draft.code) }
    var qty by remember(draft) { mutableIntStateOf(draft.qty) }
    var reason by remember(draft) {
        mutableStateOf(if (draft.method == InputMethod.OCR) "바코드 손상" else REASONS[0])
    }
    val focus = remember { FocusRequester() }
    val isEdit = draft.mode == EntryDraft.Mode.EDIT

    val fixed = EpmaCode.correct(code)
    val finalCode = if (!EpmaCode.isValid(code) && EpmaCode.isValid(fixed)) fixed else EpmaCode.normalize(code)
    val valid = EpmaCode.isValid(finalCode)
    val canSave = finalCode.isNotEmpty() && (valid || !s.strictFormat)

    val pool = (s.expected.map { it.code } + s.records.map { it.code }).distinct()
    val suggestions = if (code.length >= 3 && !valid) pool.filter { it.startsWith(EpmaCode.normalize(code)) }.take(4) else emptyList()

    fun close() { app.entry = null }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(onClick = ::close), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Color.White)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}.imePadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    when {
                        isEdit -> "기록 수정"
                        draft.method == InputMethod.OCR -> "글자 읽기 결과 확인"
                        else -> "직접 입력"
                    },
                    color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                )

                if (isEdit) {
                    Column(Modifier.fillMaxWidth().background(C.ground, RoundedCornerShape(14.dp)).padding(12.dp)) {
                        Text("기존 값", color = C.text2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(draft.originalCode, color = C.text2, fontFamily = Mono, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text(if (isEdit) "고친 값" else "제품코드 · 영문 대문자·숫자", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Column(
                    Modifier.fillMaxWidth().border(2.dp, C.blue, RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicTextField(
                        value = code,
                        onValueChange = { v -> code = EpmaCode.normalize(v).take(20) },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.ink),
                        cursorBrush = SolidColor(C.blue),
                        // Password 키보드 = 영문 자판으로 고정 (한글로 바뀌지 않게), 글자는 그대로 보임
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                        visualTransformation = VisualTransformation.None,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    if (code.isNotEmpty()) CodeSegments(finalCode, size = 16.sp, dark = false)
                    val msg = when {
                        code.isEmpty() -> ""
                        valid && finalCode != EpmaCode.normalize(code) -> "자리 규칙으로 교정: $finalCode"
                        valid -> EpmaCode.describe(finalCode).joinToString(" · ") + " — 형식 정상"
                        finalCode.length < EpmaCode.LENGTH -> "${finalCode.length}/15자리"
                        else -> "EPMA 형식이 아닙니다"
                    }
                    if (msg.isNotEmpty()) Text(msg, color = if (valid) C.green else C.text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                if (suggestions.isNotEmpty()) {
                    Text("목록에서 찾기", color = C.text2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    suggestions.forEach { sug ->
                        Text(
                            sug, color = C.ink, fontFamily = Mono, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().height(48.dp).border(1.5.dp, C.border, RoundedCornerShape(12.dp))
                                .clickable { code = sug }.padding(horizontal = 14.dp, vertical = 13.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("수량", color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    StepButton(Icons.Filled.Remove, "빼기") { if (qty > 1) qty-- }
                    Text("$qty", fontFamily = Mono, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.ink,
                        textAlign = TextAlign.Center, modifier = Modifier.width(56.dp))
                    StepButton(Icons.Filled.Add, "더하기") { qty++ }
                }

                if (!isEdit) {
                    Text("사유", color = C.text2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        REASONS.forEach { r ->
                            val on = r == reason
                            Text(
                                r, color = if (on) C.blue else Color(0xFF3A414A), fontSize = 13.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, textAlign = TextAlign.Center,
                                modifier = Modifier.weight(if (r == REASONS[0]) 1.3f else 1f).height(44.dp)
                                    .clip(RoundedCornerShape(12.dp)).background(if (on) C.blueSoft else Color.White)
                                    .border(1.5.dp, if (on) C.blue else C.border, RoundedCornerShape(12.dp))
                                    .clickable { reason = r }.padding(top = 12.dp),
                            )
                        }
                    }
                }

                Text(
                    if (isEdit) "이 기록을 고친 값으로 바꿉니다. 새 기록은 생기지 않고, 엑셀에 \"수정 전 코드\"가 남아요."
                    else "새 기록 +1, 입력방식 \"${draft.method.label}\"으로 남고 \"재부착 필요\" 목록에 올라갑니다.",
                    color = C.text2, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().background(C.ground, RoundedCornerShape(10.dp)).padding(10.dp),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isEdit) {
                        BigButton("기록 삭제", Modifier.weight(1f), bg = C.redSoft, fg = Color(0xFFB4232F)) {
                            draft.recordId?.let { app.deleteRecord(it) }; close()
                        }
                    } else {
                        BigButton("취소", Modifier.weight(1f), bg = C.ground, fg = C.ink) { close() }
                    }
                    BigButton(if (isEdit) "수정 저장" else "기록", Modifier.weight(2f), enabled = canSave) {
                        if (isEdit) {
                            draft.recordId?.let { app.editRecord(it, finalCode, qty) }
                        } else {
                            app.record(finalCode, draft.method, qty, reason)
                        }
                        close()
                    }
                }
                if (isEdit) {
                    Text("닫기", color = C.text2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clickable { close() }.padding(10.dp))
                }
            }
        }
    }
    LaunchedEffect(draft) { runCatching { focus.requestFocus() } }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(C.ground).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = C.ink) }
}
