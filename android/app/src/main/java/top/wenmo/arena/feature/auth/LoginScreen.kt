package top.wenmo.arena.feature.auth

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import top.wenmo.arena.ui.common.WenmoButton
import top.wenmo.arena.ui.common.WenmoGroup
import top.wenmo.arena.ui.common.WenmoHint
import top.wenmo.arena.ui.common.WenmoPage
import top.wenmo.arena.ui.nav.Routes
import top.wenmo.arena.ui.theme.LocalWenmoColors
import top.wenmo.arena.ui.common.WIcon as Icon
import top.wenmo.arena.ui.common.WText as Text
import top.wenmo.arena.ui.common.WTextButton as TextButton
import top.wenmo.arena.ui.common.WTextField as TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 登录页：账号密码登录 + 访客模式入口 */
@Composable
fun LoginScreen(mNavController: NavController, mViewModel: AuthViewModel = viewModel { AuthViewModel() }) {
    val mError by mViewModel.loginError.collectAsStateWithLifecycle()
    val mIsLoggedIn by mViewModel.isLoggedIn.collectAsStateWithLifecycle()
    val mOauthEnabled by mViewModel.oauthEnabled.collectAsStateWithLifecycle()
    val mProviderName by mViewModel.oauthProviderName.collectAsStateWithLifecycle()
    val mContext = LocalContext.current
    val mOAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { mResult ->
        val mData = mResult.data
        if (mResult.resultCode == Activity.RESULT_OK) {
            mData?.getStringExtra(OAuthActivity.EXTRA_CODE)?.takeIf { it.isNotBlank() }?.let {
                mViewModel.loginWithOAuthCode(it)
            }
        } else {
            mData?.getStringExtra(OAuthActivity.EXTRA_ERROR)?.let { mViewModel.postLoginError(it) }
        }
    }
    val mInitiallyLoggedIn = remember { mIsLoggedIn }
    LaunchedEffect(mIsLoggedIn) {
        if (mIsLoggedIn && !mInitiallyLoggedIn) {
            mViewModel.refreshMe()
            Toast.makeText(mContext, "登录成功，账号状态已同步", Toast.LENGTH_SHORT).show()
            if (mNavController.previousBackStackEntry != null) mNavController.popBackStack()
        }
    }
    var mUsername by remember { mutableStateOf("") }
    var mPassword by remember { mutableStateOf("") }
    var mNickname by remember { mutableStateOf("") }
    var mRegisterMode by remember { mutableStateOf(false) }
    val mWenmo = LocalWenmoColors.current

    WenmoPage(
        mTitle = if (mRegisterMode) "注册账号" else "登录",
        mSubtitle = "同步战绩与排行榜 · 支持天空岛通行证",
        mOnBack = { mNavController.popBackStack() }
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .background(MiuixTheme.colorScheme.primary, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.School,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp)
                )
            }
            Text(
                text = "语文大比拼",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "登录后对局成绩会计入排行榜",
                fontSize = 13.sp,
                color = mWenmo.onSurfaceVariant
            )
        }

        if (mOauthEnabled) {
            WenmoButton(
                mText = "使用${mProviderName}登录",
                mOnClick = { mOAuthLauncher.launch(OAuthActivity.createIntent(mContext)) },
                mModifier = Modifier.fillMaxWidth()
            )
            WenmoHint("推荐：一次注册，网页端与 App 账号互通")
            Text(
                text = "或使用游戏账号密码",
                fontSize = 12.sp,
                color = mWenmo.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
            )
        }

        WenmoGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (mRegisterMode) {
                    TextField(
                        value = mNickname,
                        onValueChange = { mNickname = it.take(20) },
                        label = "昵称（2–20 个字符）",
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = mWenmo.onSurfaceVariant
                            )
                        }
                    )
                }
                TextField(
                    value = mUsername,
                    onValueChange = { mUsername = it },
                    label = "用户名",
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = mWenmo.onSurfaceVariant
                        )
                    }
                )
                TextField(
                    value = mPassword,
                    onValueChange = { mPassword = it },
                    label = "密码",
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = mWenmo.onSurfaceVariant
                        )
                    }
                )
                mError?.let {
                    Text(
                        text = it,
                        fontSize = 13.sp,
                        color = mWenmo.danger,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                WenmoButton(
                    mText = if (mRegisterMode) "注册并登录" else "登录",
                    mOnClick = {
                        if (mRegisterMode) {
                            mViewModel.register(mUsername, mPassword, mNickname)
                        } else {
                            mViewModel.login(mUsername, mPassword)
                        }
                    },
                    mModifier = Modifier.fillMaxWidth()
                )
            }
        }

        TextButton(
            text = if (mRegisterMode) "已有账号？返回登录" else "还没有账号？立即注册",
            onClick = { mRegisterMode = !mRegisterMode },
            modifier = Modifier.fillMaxWidth()
        )
        TextButton(
            text = "以游客身份继续 · 战绩不保存",
            onClick = { mNavController.popBackStack(Routes.HOME, false) },
            modifier = Modifier.fillMaxWidth()
        )
        WenmoHint("游客可随时在「我的」页面登录升级为正式账号")
    }
}
