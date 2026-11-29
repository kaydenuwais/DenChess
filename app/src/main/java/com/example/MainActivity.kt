package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateChessTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChessUiState(
  val gameState: GameState = ChessEngine.createInitialState(),
  val history: List<GameState> = emptyList(),
  val selectedSquare: Square? = null,
  val legalMovesForSelected: List<ChessMove> = emptyList(),
  val pendingPromotionMoves: List<ChessMove>? = null,
  val gameMode: GameMode = GameMode.VS_AI,
  val aiDifficulty: AiDifficulty = AiDifficulty.CLUB,
  val humanColor: PieceColor = PieceColor.WHITE,
  val boardFlipped: Boolean = false,
  val boardPalette: BoardPalette = BoardPalette.SLATE_GREEN,
  val isAiThinking: Boolean = false,
  val showGameOverDialog: Boolean = false,
) {
  val canUndo: Boolean
    get() =
      when {
        history.isEmpty() -> false
        gameMode == GameMode.PASS_AND_PLAY -> true
        isAiThinking -> true
        else -> history.any { it.turn == humanColor }
      }
}

class ChessViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(ChessUiState())
  val uiState: StateFlow<ChessUiState> = _uiState.asStateFlow()

  private var aiJob: Job? = null

  fun onSquareClicked(square: Square) {
    val current = _uiState.value
    if (current.gameState.isGameOver || current.isAiThinking) return
    if (current.pendingPromotionMoves != null) return
    if (current.gameMode == GameMode.VS_AI && current.gameState.turn != current.humanColor) return

    val selected = current.selectedSquare
    if (selected != null) {
      val matchingMoves = current.legalMovesForSelected.filter { it.to == square }
      if (matchingMoves.isNotEmpty()) {
        if (matchingMoves.size > 1 && matchingMoves.all { it.promotion != null }) {
          _uiState.update { it.copy(pendingPromotionMoves = matchingMoves) }
        } else {
          commitMove(matchingMoves.first())
        }
        return
      }
    }

    val tappedPiece = current.gameState.pieceAt(square)
    if (tappedPiece != null && tappedPiece.color == current.gameState.turn) {
      if (selected == square) {
        _uiState.update { it.copy(selectedSquare = null, legalMovesForSelected = emptyList()) }
      } else {
        val legal = ChessEngine.getLegalMovesForSquare(current.gameState, square)
        _uiState.update { it.copy(selectedSquare = square, legalMovesForSelected = legal) }
      }
    } else {
      _uiState.update { it.copy(selectedSquare = null, legalMovesForSelected = emptyList()) }
    }
  }

  fun onPromotionPieceSelected(pieceType: PieceType) {
    val pending = _uiState.value.pendingPromotionMoves ?: return
    val chosenMove = pending.firstOrNull { it.promotion == pieceType } ?: return
    _uiState.update { it.copy(pendingPromotionMoves = null) }
    commitMove(chosenMove)
  }

  fun onDismissPromotion() {
    _uiState.update { it.copy(pendingPromotionMoves = null) }
  }

  fun onNewGame() {
    aiJob?.cancel()
    val current = _uiState.value
    val freshState = ChessEngine.createInitialState()
    _uiState.update {
      it.copy(
        gameState = freshState,
        history = emptyList(),
        selectedSquare = null,
        legalMovesForSelected = emptyList(),
        pendingPromotionMoves = null,
        isAiThinking = false,
        showGameOverDialog = false,
      )
    }
    triggerAiIfNeeded()
  }

  fun onUndoMove() {
    aiJob?.cancel()
    val current = _uiState.value
    if (!current.canUndo) return

    val newHistory: List<GameState>
    val targetState: GameState
    if (current.gameMode == GameMode.PASS_AND_PLAY || current.isAiThinking) {
      targetState = current.history.last()
      newHistory = current.history.dropLast(1)
    } else {
      val idx = current.history.indexOfLast { it.turn == current.humanColor }
      if (idx == -1) return
      targetState = current.history[idx]
      newHistory = current.history.subList(0, idx)
    }

    _uiState.update {
      it.copy(
        gameState = targetState,
        history = newHistory,
        selectedSquare = null,
        legalMovesForSelected = emptyList(),
        pendingPromotionMoves = null,
        isAiThinking = false,
        showGameOverDialog = false,
      )
    }
  }

  fun onFlipBoard() {
    _uiState.update { it.copy(boardFlipped = !it.boardFlipped) }
  }

  fun onToggleBoardPalette() {
    _uiState.update {
      val next =
        if (it.boardPalette == BoardPalette.SLATE_GREEN) BoardPalette.WALNUT_WOOD
        else BoardPalette.SLATE_GREEN
      it.copy(boardPalette = next)
    }
  }

  fun onSetGameMode(mode: GameMode) {
    if (_uiState.value.gameMode == mode) return
    aiJob?.cancel()
    _uiState.update {
      it.copy(
        gameMode = mode,
        selectedSquare = null,
        legalMovesForSelected = emptyList(),
        pendingPromotionMoves = null,
        isAiThinking = false,
      )
    }
    triggerAiIfNeeded()
  }

  fun onSetAiDifficulty(difficulty: AiDifficulty) {
    _uiState.update { it.copy(aiDifficulty = difficulty) }
  }

  fun onToggleHumanColor() {
    aiJob?.cancel()
    val nextColor = _uiState.value.humanColor.opposite()
    _uiState.update {
      it.copy(
        humanColor = nextColor,
        boardFlipped = nextColor == PieceColor.BLACK,
        selectedSquare = null,
        legalMovesForSelected = emptyList(),
        pendingPromotionMoves = null,
        isAiThinking = false,
      )
    }
    triggerAiIfNeeded()
  }

  fun onDismissGameOverDialog() {
    _uiState.update { it.copy(showGameOverDialog = false) }
  }

  private fun commitMove(move: ChessMove) {
    val current = _uiState.value
    val nextState = ChessEngine.makeMove(current.gameState, move)
    _uiState.update {
      it.copy(
        gameState = nextState,
        history = it.history + current.gameState,
        selectedSquare = null,
        legalMovesForSelected = emptyList(),
        pendingPromotionMoves = null,
        showGameOverDialog = nextState.isGameOver,
      )
    }
    triggerAiIfNeeded()
  }

  private fun triggerAiIfNeeded() {
    val current = _uiState.value
    if (
      current.gameMode == GameMode.VS_AI &&
        !current.gameState.isGameOver &&
        current.gameState.turn != current.humanColor
    ) {
      val stateSnapshot = current.gameState
      val difficulty = current.aiDifficulty
      aiJob?.cancel()
      aiJob =
        viewModelScope.launch {
          _uiState.update { it.copy(isAiThinking = true) }
          val bestMove =
            withContext(Dispatchers.Default) {
              // Brief pause so human move highlight is perceptible before AI responds
              delay(160L)
              ChessAI.findBestMove(stateSnapshot, difficulty)
            }
          if (bestMove != null && _uiState.value.gameState == stateSnapshot) {
            val afterAi = ChessEngine.makeMove(stateSnapshot, bestMove)
            _uiState.update {
              it.copy(
                gameState = afterAi,
                history = it.history + stateSnapshot,
                isAiThinking = false,
                selectedSquare = null,
                legalMovesForSelected = emptyList(),
                showGameOverDialog = afterAi.isGameOver,
              )
            }
          } else {
            _uiState.update { it.copy(isAiThinking = false) }
          }
        }
    }
  }
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )
    setContent { SlateChessTheme { SlateChessApp() } }
  }
}

@Composable
fun SlateChessApp(viewModel: ChessViewModel = viewModel()) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  val backgroundBrush =
    Brush.verticalGradient(
      colors =
        listOf(
          MaterialTheme.colorScheme.background,
          Color(0xFF121C18),
          MaterialTheme.colorScheme.background,
        )
    )

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(backgroundBrush)
          .padding(innerPadding)
          .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 700.dp && maxWidth > maxHeight

        if (isWideLayout) {
          WideChessLayout(
            uiState = uiState,
            onSquareClick = viewModel::onSquareClicked,
            onSetGameMode = viewModel::onSetGameMode,
            onSetAiDifficulty = viewModel::onSetAiDifficulty,
            onToggleHumanColor = viewModel::onToggleHumanColor,
            onTogglePalette = viewModel::onToggleBoardPalette,
            onUndo = viewModel::onUndoMove,
            onFlip = viewModel::onFlipBoard,
            onNewGame = viewModel::onNewGame,
          )
        } else {
          PortraitChessLayout(
            uiState = uiState,
            onSquareClick = viewModel::onSquareClicked,
            onSetGameMode = viewModel::onSetGameMode,
            onSetAiDifficulty = viewModel::onSetAiDifficulty,
            onToggleHumanColor = viewModel::onToggleHumanColor,
            onTogglePalette = viewModel::onToggleBoardPalette,
            onUndo = viewModel::onUndoMove,
            onFlip = viewModel::onFlipBoard,
            onNewGame = viewModel::onNewGame,
          )
        }
      }
    }
  }

  val pendingPromotions = uiState.pendingPromotionMoves
  if (pendingPromotions != null) {
    PromotionDialog(
      color = uiState.gameState.turn,
      onSelectPiece = viewModel::onPromotionPieceSelected,
      onDismiss = viewModel::onDismissPromotion,
    )
  }

  if (uiState.showGameOverDialog && uiState.gameState.isGameOver) {
    GameOverDialog(
      gameState = uiState.gameState,
      onNewGame = viewModel::onNewGame,
      onDismiss = viewModel::onDismissGameOverDialog,
    )
  }
}

@Composable
private fun PortraitChessLayout(
  uiState: ChessUiState,
  onSquareClick: (Square) -> Unit,
  onSetGameMode: (GameMode) -> Unit,
  onSetAiDifficulty: (AiDifficulty) -> Unit,
  onToggleHumanColor: () -> Unit,
  onTogglePalette: () -> Unit,
  onUndo: () -> Unit,
  onFlip: () -> Unit,
  onNewGame: () -> Unit,
) {
  val topColor = if (uiState.boardFlipped) PieceColor.WHITE else PieceColor.BLACK
  val bottomColor = topColor.opposite()

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      HeaderBar(
        uiState = uiState,
        onSetGameMode = onSetGameMode,
        onTogglePalette = onTogglePalette,
      )

      if (uiState.gameMode == GameMode.VS_AI) {
        AiConfigStrip(
          difficulty = uiState.aiDifficulty,
          humanColor = uiState.humanColor,
          onSelectDifficulty = onSetAiDifficulty,
          onToggleHumanColor = onToggleHumanColor,
        )
      }

      PlayerBannerForColor(color = topColor, uiState = uiState)
    }

    Spacer(modifier = Modifier.height(6.dp))

    ChessBoard(
      gameState = uiState.gameState,
      selectedSquare = uiState.selectedSquare,
      legalMovesForSelected = uiState.legalMovesForSelected,
      boardFlipped = uiState.boardFlipped,
      palette = uiState.boardPalette,
      interactionEnabled =
        !uiState.isAiThinking &&
          !uiState.gameState.isGameOver &&
          (uiState.gameMode == GameMode.PASS_AND_PLAY ||
            uiState.gameState.turn == uiState.humanColor),
      onSquareClick = onSquareClick,
      modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
    )

    Spacer(modifier = Modifier.height(6.dp))

    Column(
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      PlayerBannerForColor(color = bottomColor, uiState = uiState)

      MoveHistoryStrip(moveHistory = uiState.gameState.moveHistory)

      ActionControlBar(
        canUndo = uiState.canUndo,
        turnText = turnStatusText(uiState),
        onUndo = onUndo,
        onFlip = onFlip,
        onNewGame = onNewGame,
      )
    }
  }
}

@Composable
private fun WideChessLayout(
  uiState: ChessUiState,
  onSquareClick: (Square) -> Unit,
  onSetGameMode: (GameMode) -> Unit,
  onSetAiDifficulty: (AiDifficulty) -> Unit,
  onToggleHumanColor: () -> Unit,
  onTogglePalette: () -> Unit,
  onUndo: () -> Unit,
  onFlip: () -> Unit,
  onNewGame: () -> Unit,
) {
  val topColor = if (uiState.boardFlipped) PieceColor.WHITE else PieceColor.BLACK
  val bottomColor = topColor.opposite()

  Row(
    modifier = Modifier.fillMaxSize(),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.weight(1f).fillMaxHeight(),
      contentAlignment = Alignment.Center,
    ) {
      ChessBoard(
        gameState = uiState.gameState,
        selectedSquare = uiState.selectedSquare,
        legalMovesForSelected = uiState.legalMovesForSelected,
        boardFlipped = uiState.boardFlipped,
        palette = uiState.boardPalette,
        interactionEnabled =
          !uiState.isAiThinking &&
            !uiState.gameState.isGameOver &&
            (uiState.gameMode == GameMode.PASS_AND_PLAY ||
              uiState.gameState.turn == uiState.humanColor),
        onSquareClick = onSquareClick,
        modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp),
      )
    }

    Column(
      modifier =
        Modifier.widthIn(min = 280.dp, max = 420.dp)
          .fillMaxHeight()
          .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      HeaderBar(
        uiState = uiState,
        onSetGameMode = onSetGameMode,
        onTogglePalette = onTogglePalette,
      )

      if (uiState.gameMode == GameMode.VS_AI) {
        AiConfigStrip(
          difficulty = uiState.aiDifficulty,
          humanColor = uiState.humanColor,
          onSelectDifficulty = onSetAiDifficulty,
          onToggleHumanColor = onToggleHumanColor,
        )
      }

      PlayerBannerForColor(color = topColor, uiState = uiState)
      PlayerBannerForColor(color = bottomColor, uiState = uiState)

      MoveHistoryStrip(moveHistory = uiState.gameState.moveHistory)

      Spacer(modifier = Modifier.weight(1f, fill = true))

      ActionControlBar(
        canUndo = uiState.canUndo,
        turnText = turnStatusText(uiState),
        onUndo = onUndo,
        onFlip = onFlip,
        onNewGame = onNewGame,
      )
    }
  }
}

@Composable
private fun HeaderBar(
  uiState: ChessUiState,
  onSetGameMode: (GameMode) -> Unit,
  onTogglePalette: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
      SingleChoiceSegmentedButtonRow(
        modifier = Modifier.height(40.dp).testTag("mode_selector")
      ) {
        SegmentedButton(
          selected = uiState.gameMode == GameMode.VS_AI,
          onClick = { onSetGameMode(GameMode.VS_AI) },
          shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          icon = {
            Icon(
              imageVector = Icons.Filled.Computer,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
          },
          modifier = Modifier.testTag("mode_vs_ai"),
        ) {
          Text(
            text = stringResource(R.string.mode_vs_ai),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }
        SegmentedButton(
          selected = uiState.gameMode == GameMode.PASS_AND_PLAY,
          onClick = { onSetGameMode(GameMode.PASS_AND_PLAY) },
          shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          icon = {
            Icon(
              imageVector = Icons.Filled.People,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
          },
          modifier = Modifier.testTag("mode_pass_and_play"),
        ) {
          Text(
            text = stringResource(R.string.mode_pass_and_play),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }
      }

      Spacer(modifier = Modifier.width(4.dp))

      IconButton(
        onClick = onTogglePalette,
        modifier = Modifier.size(48.dp).testTag("theme_toggle_button"),
      ) {
        Icon(
          imageVector = Icons.Filled.Palette,
          contentDescription = stringResource(R.string.cd_switch_theme),
          tint =
            if (uiState.boardPalette == BoardPalette.SLATE_GREEN)
              MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.secondary,
        )
      }
    }
  }
}

@Composable
private fun AiConfigStrip(
  difficulty: AiDifficulty,
  humanColor: PieceColor,
  onSelectDifficulty: (AiDifficulty) -> Unit,
  onToggleHumanColor: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val difficulties =
      listOf(
        AiDifficulty.CASUAL to stringResource(R.string.ai_depth_casual),
        AiDifficulty.CLUB to stringResource(R.string.ai_depth_club),
        AiDifficulty.MASTER to stringResource(R.string.ai_depth_master),
      )

    difficulties.forEach { (level, label) ->
      FilterChip(
        selected = difficulty == level,
        onClick = { onSelectDifficulty(level) },
        label = {
          Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        },
        colors =
          FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
        modifier = Modifier.testTag("ai_level_${level.name.lowercase()}"),
      )
    }

    Spacer(modifier = Modifier.weight(1f))

    Surface(
      onClick = onToggleHumanColor,
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceVariant,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier.height(36.dp).testTag("play_as_toggle"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ChessPieceVector(
          piece = ChessPiece(PieceType.PAWN, humanColor),
          modifier = Modifier.size(18.dp),
        )
        Text(
          text =
            if (humanColor == PieceColor.WHITE) stringResource(R.string.player_white)
            else stringResource(R.string.player_black),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

@Composable
private fun PlayerBannerForColor(color: PieceColor, uiState: ChessUiState) {
  val gameState = uiState.gameState
  val isWhite = color == PieceColor.WHITE
  val name =
    if (uiState.gameMode == GameMode.VS_AI) {
      if (color == uiState.humanColor) {
        val side =
          if (isWhite) stringResource(R.string.player_white)
          else stringResource(R.string.player_black)
        "$side (${stringResource(R.string.you_label)})"
      } else {
        stringResource(R.string.player_ai)
      }
    } else {
      if (isWhite) stringResource(R.string.player_white)
      else stringResource(R.string.player_black)
    }

  val whiteAdvantage = gameState.whiteMaterialAdvantage()
  val advantageForThisSide = if (isWhite) whiteAdvantage else -whiteAdvantage
  val capturedByThisSide =
    if (isWhite) gameState.capturedByWhite else gameState.capturedByBlack

  val isActiveTurn = !gameState.isGameOver && gameState.turn == color
  val isAiThinking =
    uiState.isAiThinking && uiState.gameMode == GameMode.VS_AI && color != uiState.humanColor
  val isInCheck =
    (gameState.status == GameStatus.CHECK || gameState.status == GameStatus.CHECKMATE) &&
      gameState.turn == color

  PlayerBanner(
    label = name,
    pieceColor = color,
    isActiveTurn = isActiveTurn,
    isAiThinking = isAiThinking,
    isInCheck = isInCheck,
    capturedPieces = capturedByThisSide,
    materialAdvantage = advantageForThisSide.coerceAtLeast(0),
  )
}

@Composable
private fun MoveHistoryStrip(moveHistory: List<String>) {
  val listState = rememberLazyListState()
  val movePairs = moveHistory.chunked(2)

  LaunchedEffect(movePairs.size) {
    if (movePairs.isNotEmpty()) {
      listState.animateScrollToItem(movePairs.lastIndex)
    }
  }

  Surface(
    modifier = Modifier.fillMaxWidth().height(36.dp).testTag("move_history_strip"),
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
  ) {
    if (movePairs.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
      ) {
        Text(
          text = stringResource(R.string.turn_white),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxSize(),
      ) {
        itemsIndexed(movePairs) { index, pair ->
          val moveNumber = index + 1
          val text =
            if (pair.size == 2) "$moveNumber. ${pair[0]} ${pair[1]}"
            else "$moveNumber. ${pair[0]}"
          val isLatest = index == movePairs.lastIndex
          Text(
            text = text,
            fontFamily = MonoFontFamily,
            fontWeight = if (isLatest) FontWeight.Bold else FontWeight.Normal,
            style = MaterialTheme.typography.labelMedium,
            color =
              if (isLatest) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun ActionControlBar(
  canUndo: Boolean,
  turnText: String,
  onUndo: () -> Unit,
  onFlip: () -> Unit,
  onNewGame: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(
        onClick = onUndo,
        enabled = canUndo,
        modifier = Modifier.weight(1f).height(48.dp).testTag("undo_button"),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.Undo,
          contentDescription = stringResource(R.string.cd_undo_move),
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = stringResource(R.string.action_undo), maxLines = 1)
      }

      OutlinedButton(
        onClick = onFlip,
        modifier = Modifier.weight(1f).height(48.dp).testTag("flip_board_button"),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.SwapVert,
          contentDescription = stringResource(R.string.cd_flip_board),
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = stringResource(R.string.action_flip), maxLines = 1)
      }

      FilledTonalButton(
        onClick = onNewGame,
        modifier = Modifier.weight(1.1f).height(48.dp).testTag("new_game_button"),
        shape = RoundedCornerShape(12.dp),
        colors =
          ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
        contentPadding = PaddingValues(horizontal = 8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = stringResource(R.string.cd_new_game),
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = stringResource(R.string.action_new_game), maxLines = 1)
      }
    }

    Text(
      text = turnText,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.align(Alignment.CenterHorizontally).testTag("status_label"),
    )
  }
}

@Composable
private fun turnStatusText(uiState: ChessUiState): String {
  val gs = uiState.gameState
  return when (gs.status) {
    GameStatus.CHECKMATE ->
      if (gs.winner == PieceColor.WHITE) stringResource(R.string.winner_white)
      else stringResource(R.string.winner_black)
    GameStatus.STALEMATE -> stringResource(R.string.game_over_stalemate)
    GameStatus.INSUFFICIENT_MATERIAL -> stringResource(R.string.game_over_insufficient)
    GameStatus.CHECK -> {
      val turnStr =
        if (gs.turn == PieceColor.WHITE) stringResource(R.string.turn_white)
        else stringResource(R.string.turn_black)
      "$turnStr • ${stringResource(R.string.status_check)}"
    }
    GameStatus.ONGOING ->
      if (uiState.isAiThinking) stringResource(R.string.ai_thinking)
      else if (gs.turn == PieceColor.WHITE) stringResource(R.string.turn_white)
      else stringResource(R.string.turn_black)
  }
}
