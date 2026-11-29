package com.example

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CheckCrimson
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBoardDark
import com.example.ui.theme.SlateBoardFrame
import com.example.ui.theme.SlateBoardLastMoveDark
import com.example.ui.theme.SlateBoardLastMoveLight
import com.example.ui.theme.SlateBoardLight
import com.example.ui.theme.SlateBoardSelectedDark
import com.example.ui.theme.SlateBoardSelectedLight
import com.example.ui.theme.WoodBoardDark
import com.example.ui.theme.WoodBoardFrame
import com.example.ui.theme.WoodBoardLastMoveDark
import com.example.ui.theme.WoodBoardLastMoveLight
import com.example.ui.theme.WoodBoardLight
import com.example.ui.theme.WoodBoardSelectedDark
import com.example.ui.theme.WoodBoardSelectedLight

@Composable
fun ChessBoard(
  gameState: GameState,
  selectedSquare: Square?,
  legalMovesForSelected: List<ChessMove>,
  boardFlipped: Boolean,
  palette: BoardPalette,
  interactionEnabled: Boolean,
  onSquareClick: (Square) -> Unit,
  modifier: Modifier = Modifier,
) {
  val frameColor =
    if (palette == BoardPalette.SLATE_GREEN) SlateBoardFrame else WoodBoardFrame
  val legalTargets = legalMovesForSelected.associateBy { it.to }

  Surface(
    modifier =
      modifier
        .aspectRatio(1f)
        .shadow(12.dp, RoundedCornerShape(12.dp))
        .testTag("chess_board"),
    shape = RoundedCornerShape(12.dp),
    color = frameColor,
    border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(6.dp).clip(RoundedCornerShape(6.dp))
    ) {
      for (visualRow in 0..7) {
        val boardRow = if (boardFlipped) 7 - visualRow else visualRow
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
          for (visualCol in 0..7) {
            val boardCol = if (boardFlipped) 7 - visualCol else visualCol
            val square = Square(boardRow, boardCol)
            val piece = gameState.board[boardRow][boardCol]
            val isLightSquare = (boardRow + boardCol) % 2 == 0
            val isSelected = selectedSquare == square
            val isLastMove =
              gameState.lastMove?.from == square || gameState.lastMove?.to == square
            val legalMove = legalTargets[square]
            val isKingInCheck = gameState.inCheckKingSquare == square

            val rankLabel = if (visualCol == 0) (8 - boardRow).toString() else null
            val fileLabel = if (visualRow == 7) ('a' + boardCol).toString() else null

            BoardSquare(
              square = square,
              piece = piece,
              isLightSquare = isLightSquare,
              isSelected = isSelected,
              isLastMove = isLastMove,
              legalMove = legalMove,
              isKingInCheck = isKingInCheck,
              rankLabel = rankLabel,
              fileLabel = fileLabel,
              palette = palette,
              interactionEnabled = interactionEnabled,
              onClick = { onSquareClick(square) },
              modifier = Modifier.weight(1f).fillMaxSize(),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun BoardSquare(
  square: Square,
  piece: ChessPiece?,
  isLightSquare: Boolean,
  isSelected: Boolean,
  isLastMove: Boolean,
  legalMove: ChessMove?,
  isKingInCheck: Boolean,
  rankLabel: String?,
  fileLabel: String?,
  palette: BoardPalette,
  interactionEnabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val baseLight = if (palette == BoardPalette.SLATE_GREEN) SlateBoardLight else WoodBoardLight
  val baseDark = if (palette == BoardPalette.SLATE_GREEN) SlateBoardDark else WoodBoardDark
  val lastLight =
    if (palette == BoardPalette.SLATE_GREEN) SlateBoardLastMoveLight else WoodBoardLastMoveLight
  val lastDark =
    if (palette == BoardPalette.SLATE_GREEN) SlateBoardLastMoveDark else WoodBoardLastMoveDark
  val selLight =
    if (palette == BoardPalette.SLATE_GREEN) SlateBoardSelectedLight else WoodBoardSelectedLight
  val selDark =
    if (palette == BoardPalette.SLATE_GREEN) SlateBoardSelectedDark else WoodBoardSelectedDark

  val targetColor =
    when {
      isSelected -> if (isLightSquare) selLight else selDark
      isLastMove -> if (isLightSquare) lastLight else lastDark
      else -> if (isLightSquare) baseLight else baseDark
    }
  val squareColor by animateColorAsState(targetValue = targetColor, animationSpec = tween(140))

  val labelColor = if (isLightSquare) baseDark else baseLight
  val pieceDesc =
    if (piece != null) {
      "${piece.color.name.lowercase()} ${piece.type.name.lowercase()} on ${square.toAlgebraic()}"
    } else {
      "empty square ${square.toAlgebraic()}"
    }

  Box(
    modifier =
      modifier
        .background(squareColor)
        .clickable(enabled = interactionEnabled, onClick = onClick)
        .testTag("square_${square.toAlgebraic()}")
        .semantics { contentDescription = pieceDesc }
  ) {
    // King in check radial glow
    if (isKingInCheck) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
          brush =
            Brush.radialGradient(
              colors =
                listOf(
                  CheckCrimson.copy(alpha = 0.85f),
                  CheckCrimson.copy(alpha = 0.35f),
                  Color.Transparent,
                ),
              center = center,
              radius = size.minDimension * 0.55f,
            )
        )
      }
    }

    // Coordinate labels
    if (rankLabel != null) {
      Text(
        text = rankLabel,
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 9.sp,
        lineHeight = 9.sp,
        color = labelColor.copy(alpha = 0.88f),
        modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp, top = 1.dp),
      )
    }

    if (fileLabel != null) {
      Text(
        text = fileLabel,
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 9.sp,
        lineHeight = 9.sp,
        color = labelColor.copy(alpha = 0.88f),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 1.dp),
      )
    }

    // Chess Piece Vector
    if (piece != null) {
      ChessPieceVector(
        piece = piece,
        modifier = Modifier.fillMaxSize().padding(3.dp),
      )
    }

    // Legal move indicator
    if (legalMove != null) {
      val isCapture = legalMove.capturedPiece != null || legalMove.isEnPassant
      Canvas(modifier = Modifier.fillMaxSize()) {
        val indicatorColor = Color(0xFF141B18).copy(alpha = if (isCapture) 0.38f else 0.28f)
        if (isCapture) {
          drawCircle(
            color = indicatorColor,
            radius = size.minDimension * 0.43f,
            style = Stroke(width = size.minDimension * 0.09f),
          )
        } else {
          drawCircle(
            color = indicatorColor,
            radius = size.minDimension * 0.16f,
          )
        }
      }
    }
  }
}

@Composable
fun PlayerBanner(
  label: String,
  pieceColor: PieceColor,
  isActiveTurn: Boolean,
  isAiThinking: Boolean,
  isInCheck: Boolean,
  capturedPieces: List<ChessPiece>,
  materialAdvantage: Int,
  modifier: Modifier = Modifier,
) {
  val borderColor =
    when {
      isInCheck -> MaterialTheme.colorScheme.error
      isActiveTurn -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    }
  val containerColor =
    if (isActiveTurn) MaterialTheme.colorScheme.surfaceContainerHigh
    else MaterialTheme.colorScheme.surface

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = containerColor,
    border = BorderStroke(1.5.dp, borderColor),
    tonalElevation = if (isActiveTurn) 4.dp else 1.dp,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          // Color King Avatar Pill
          Box(
            modifier =
              Modifier.size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                  if (pieceColor == PieceColor.WHITE) Color(0xFFEDEAE0) else Color(0xFF202624)
                )
                .border(
                  1.dp,
                  MaterialTheme.colorScheme.outline,
                  RoundedCornerShape(8.dp),
                ),
            contentAlignment = Alignment.Center,
          ) {
            ChessPieceVector(
              piece = ChessPiece(PieceType.KING, pieceColor),
              modifier = Modifier.size(24.dp),
            )
          }

          Spacer(modifier = Modifier.width(10.dp))

          Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (isActiveTurn) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                  modifier =
                    Modifier.size(8.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primary)
                )
              }
              if (isInCheck) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                  color = MaterialTheme.colorScheme.errorContainer,
                  shape = RoundedCornerShape(6.dp),
                ) {
                  Text(
                    text = stringResource(R.string.status_check),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
            }

            if (isAiThinking) {
              Text(
                text = stringResource(R.string.ai_thinking),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            } else if (capturedPieces.isNotEmpty()) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
              ) {
                capturedPieces.take(12).forEach { captured ->
                  ChessPieceVector(
                    piece = captured,
                    modifier = Modifier.size(16.dp),
                  )
                }
                if (capturedPieces.size > 12) {
                  Text(
                    text = "+${capturedPieces.size - 12}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp),
                  )
                }
              }
            }
          }
        }

        if (materialAdvantage > 0) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
          ) {
            Text(
              text = "+$materialAdvantage",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }

      if (isAiThinking) {
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth().height(2.dp).clip(CircleShape),
          color = MaterialTheme.colorScheme.secondary,
          trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
      }
    }
  }
}

@Composable
fun PromotionDialog(
  color: PieceColor,
  onSelectPiece: (PieceType) -> Unit,
  onDismiss: () -> Unit,
) {
  val options =
    listOf(
      PieceType.QUEEN to stringResource(R.string.piece_queen),
      PieceType.ROOK to stringResource(R.string.piece_rook),
      PieceType.BISHOP to stringResource(R.string.piece_bishop),
      PieceType.KNIGHT to stringResource(R.string.piece_knight),
    )

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("promotion_dialog"),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    title = {
      Text(
        text = stringResource(R.string.promote_pawn_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.promote_pawn_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          options.forEach { (type, title) ->
            Card(
              onClick = { onSelectPiece(type) },
              modifier =
                Modifier.weight(1f)
                  .height(82.dp)
                  .testTag("promote_${type.name.lowercase()}"),
              colors =
                CardDefaults.cardColors(
                  containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
              Column(
                modifier = Modifier.fillMaxSize().padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
              ) {
                ChessPieceVector(
                  piece = ChessPiece(type, color),
                  modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = title,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(text = stringResource(android.R.string.cancel))
      }
    },
  )
}

@Composable
fun GameOverDialog(
  gameState: GameState,
  onNewGame: () -> Unit,
  onDismiss: () -> Unit,
) {
  val isCheckmate = gameState.status == GameStatus.CHECKMATE
  val title =
    when (gameState.status) {
      GameStatus.CHECKMATE -> stringResource(R.string.game_over_checkmate)
      GameStatus.STALEMATE -> stringResource(R.string.game_over_stalemate)
      GameStatus.INSUFFICIENT_MATERIAL -> stringResource(R.string.game_over_insufficient)
      else -> ""
    }
  val description =
    when (gameState.status) {
      GameStatus.CHECKMATE ->
        if (gameState.winner == PieceColor.WHITE) stringResource(R.string.winner_white)
        else stringResource(R.string.winner_black)
      GameStatus.STALEMATE -> stringResource(R.string.draw_stalemate_desc)
      GameStatus.INSUFFICIENT_MATERIAL -> stringResource(R.string.draw_insufficient_desc)
      else -> ""
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("game_over_dialog"),
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    icon = {
      Icon(
        imageVector = if (isCheckmate) Icons.Filled.EmojiEvents else Icons.Filled.Handshake,
        contentDescription = null,
        tint =
          if (isCheckmate) MaterialTheme.colorScheme.secondary
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(36.dp),
      )
    },
    title = {
      Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
      )
    },
    text = {
      Text(
        text = description,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    },
    confirmButton = {
      Button(
        onClick = onNewGame,
        modifier = Modifier.testTag("dialog_play_again"),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Text(text = stringResource(R.string.play_again))
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("dialog_inspect_board"),
      ) {
        Text(text = stringResource(R.string.review_board))
      }
    },
  )
}

/**
 * Crisp Staunton-style vector chess pieces rendered in Compose Canvas on a 100x100 virtual grid.
 */
@Composable
fun ChessPieceVector(
  piece: ChessPiece,
  modifier: Modifier = Modifier,
  strokeScale: Float = 1f,
) {
  Canvas(modifier = modifier) {
    val scale = size.minDimension / 100f
    val dx = (size.width - 100f * scale) / 2f
    val dy = (size.height - 100f * scale) / 2f

    val isWhite = piece.color == PieceColor.WHITE
    val fillColor = if (isWhite) Color(0xFFF8F6EE) else Color(0xFF1E2220)
    val outlineColor = if (isWhite) Color(0xFF1F2421) else Color(0xFF111312)
    val detailColor = if (isWhite) Color(0xFF282E2B) else Color(0xFFD9D6CA)
    val strokeWidth = 3.2f * strokeScale

    withTransform({
      translate(dx, dy)
      scale(scale, scale, Offset.Zero)
    }) {
      when (piece.type) {
        PieceType.PAWN -> drawPawn(fillColor, outlineColor, detailColor, strokeWidth)
        PieceType.ROOK -> drawRook(fillColor, outlineColor, detailColor, strokeWidth)
        PieceType.KNIGHT -> drawKnight(fillColor, outlineColor, detailColor, strokeWidth, isWhite)
        PieceType.BISHOP -> drawBishop(fillColor, outlineColor, detailColor, strokeWidth)
        PieceType.QUEEN -> drawQueen(fillColor, outlineColor, detailColor, strokeWidth)
        PieceType.KING -> drawKing(fillColor, outlineColor, detailColor, strokeWidth)
      }
    }
  }
}

private fun DrawScope.drawFilledAndStroked(
  path: Path,
  fill: Color,
  outline: Color,
  strokeWidth: Float,
) {
  drawPath(path = path, color = fill)
  drawPath(
    path = path,
    color = outline,
    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
}

private fun DrawScope.drawPawn(
  fill: Color,
  outline: Color,
  detail: Color,
  strokeWidth: Float,
) {
  // Base & body
  val body =
    Path().apply {
      moveTo(27f, 84f)
      lineTo(73f, 84f)
      lineTo(70f, 75f)
      lineTo(62f, 71f)
      cubicTo(59f, 59f, 57f, 51f, 55f, 44f)
      lineTo(60f, 41f)
      lineTo(58f, 36f)
      lineTo(42f, 36f)
      lineTo(40f, 41f)
      lineTo(45f, 44f)
      cubicTo(43f, 51f, 41f, 59f, 38f, 71f)
      lineTo(30f, 75f)
      close()
    }
  drawFilledAndStroked(body, fill, outline, strokeWidth)

  // Head circle
  drawCircle(color = fill, radius = 12.5f, center = Offset(50f, 25f))
  drawCircle(
    color = outline,
    radius = 12.5f,
    center = Offset(50f, 25f),
    style = Stroke(width = strokeWidth),
  )

  // Base detail line
  drawLine(
    color = detail,
    start = Offset(33f, 75f),
    end = Offset(67f, 75f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawRook(
  fill: Color,
  outline: Color,
  detail: Color,
  strokeWidth: Float,
) {
  val path =
    Path().apply {
      moveTo(24f, 84f)
      lineTo(76f, 84f)
      lineTo(72f, 75f)
      lineTo(66f, 71f)
      lineTo(64f, 38f)
      lineTo(71f, 32f)
      lineTo(71f, 18f)
      lineTo(62f, 18f)
      lineTo(62f, 25f)
      lineTo(55f, 25f)
      lineTo(55f, 18f)
      lineTo(45f, 18f)
      lineTo(45f, 25f)
      lineTo(38f, 25f)
      lineTo(38f, 18f)
      lineTo(29f, 18f)
      lineTo(29f, 32f)
      lineTo(36f, 38f)
      lineTo(34f, 71f)
      lineTo(28f, 75f)
      close()
    }
  drawFilledAndStroked(path, fill, outline, strokeWidth)

  drawLine(
    color = detail,
    start = Offset(36f, 38f),
    end = Offset(64f, 38f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = detail,
    start = Offset(33f, 71f),
    end = Offset(67f, 71f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawKnight(
  fill: Color,
  outline: Color,
  detail: Color,
  strokeWidth: Float,
  isWhite: Boolean,
) {
  val path =
    Path().apply {
      moveTo(25f, 84f)
      lineTo(75f, 84f)
      lineTo(72f, 75f)
      lineTo(66f, 71f)
      cubicTo(72f, 52f, 72f, 31f, 56f, 20f)
      lineTo(57f, 12f)
      lineTo(48f, 18f)
      lineTo(43f, 13f)
      lineTo(41f, 20f)
      cubicTo(30f, 25f, 22f, 38f, 21f, 47f)
      cubicTo(20f, 52f, 25f, 56f, 30f, 55f)
      lineTo(39f, 50f)
      cubicTo(45f, 46f, 49f, 45f, 51f, 49f)
      cubicTo(44f, 55f, 36f, 62f, 34f, 71f)
      lineTo(28f, 75f)
      close()
    }
  drawFilledAndStroked(path, fill, outline, strokeWidth)

  // Eye & nostril detail
  drawCircle(
    color = if (isWhite) outline else detail,
    radius = 2.6f,
    center = Offset(36f, 32f),
  )
  // Mane accent curve
  val mane =
    Path().apply {
      moveTo(57f, 26f)
      cubicTo(65f, 36f, 65f, 53f, 60f, 67f)
    }
  drawPath(
    path = mane,
    color = detail,
    style = Stroke(width = 2.2f, cap = StrokeCap.Round),
  )
  drawLine(
    color = detail,
    start = Offset(33f, 74f),
    end = Offset(67f, 74f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawBishop(
  fill: Color,
  outline: Color,
  detail: Color,
  strokeWidth: Float,
) {
  // Top finial
  drawCircle(color = fill, radius = 5.5f, center = Offset(50f, 15f))
  drawCircle(
    color = outline,
    radius = 5.5f,
    center = Offset(50f, 15f),
    style = Stroke(width = strokeWidth),
  )

  val body =
    Path().apply {
      moveTo(25f, 84f)
      lineTo(75f, 84f)
      lineTo(71f, 75f)
      lineTo(63f, 71f)
      lineTo(59f, 54f)
      lineTo(63f, 50f)
      lineTo(58f, 46f)
      cubicTo(66f, 37f, 64f, 25f, 50f, 20f)
      cubicTo(36f, 25f, 34f, 37f, 42f, 46f)
      lineTo(37f, 50f)
      lineTo(41f, 54f)
      lineTo(37f, 71f)
      lineTo(29f, 75f)
      close()
    }
  drawFilledAndStroked(body, fill, outline, strokeWidth)

  // Mitre slash & cross
  drawLine(
    color = detail,
    start = Offset(44f, 30f),
    end = Offset(56f, 40f),
    strokeWidth = 2.4f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = detail,
    start = Offset(39f, 50f),
    end = Offset(61f, 50f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = detail,
    start = Offset(34f, 73f),
    end = Offset(66f, 73f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawQueen(
  fill: Color,
  outline: Color,
  detail: Color,
  strokeWidth: Float,
) {
  val body =
    Path().apply {
      moveTo(24f, 84f)
      lineTo(76f, 84f)
      lineTo(72f, 74f)
      lineTo(65f, 69f)
      lineTo(79f, 32f)
      lineTo(63f, 48f)
      lineTo(64f, 24f)
      lineTo(54f, 46f)
      lineTo(50f, 20f)
      lineTo(46f, 46f)
      lineTo(36f, 24f)
      lineTo(37f, 48f)
      lineTo(21f, 32f)
      lineTo(35f, 69f)
      lineTo(28f, 74f)
      close()
    }
  drawFilledAndStroked(body, fill, outline, strokeWidth)

  // Crown tip pearls
  val tips =
    listOf(
      Offset(20f, 30f),
      Offset(35f, 22f),
      Offset(50f, 18f),
      Offset(65f, 22f),
      Offset(80f, 30f),
    )
  tips.forEach { tip ->
    drawCircle(color = fill, radius = 3.8f, center = tip)
    drawCircle(
      color = outline,
      radius = 3.8f,
      center = tip,
      style = Stroke(width = strokeWidth * 0.85f),
    )
  }

  drawLine(
    color = detail,
    start = Offset(34f, 70f),
    end = Offset(66f, 70f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = detail,
    start = Offset(30f, 77f),
    end = Offset(70f, 77f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawKing(
  fill: Color,
  outline: Color,
  detail: Color,
  strokeWidth: Float,
) {
  // Cross finial
  drawLine(
    color = outline,
    start = Offset(50f, 11f),
    end = Offset(50f, 27f),
    strokeWidth = 4.2f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = outline,
    start = Offset(43f, 17f),
    end = Offset(57f, 17f),
    strokeWidth = 4.2f,
    cap = StrokeCap.Round,
  )

  val body =
    Path().apply {
      moveTo(24f, 84f)
      lineTo(76f, 84f)
      lineTo(72f, 74f)
      lineTo(66f, 69f)
      cubicTo(77f, 54f, 80f, 36f, 67f, 30f)
      cubicTo(59f, 27f, 53f, 32f, 50f, 38f)
      cubicTo(47f, 32f, 41f, 27f, 33f, 30f)
      cubicTo(20f, 36f, 23f, 54f, 34f, 69f)
      lineTo(28f, 74f)
      close()
    }
  drawFilledAndStroked(body, fill, outline, strokeWidth)

  // Center crown dome line
  drawLine(
    color = detail,
    start = Offset(50f, 38f),
    end = Offset(50f, 65f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = detail,
    start = Offset(34f, 69f),
    end = Offset(66f, 69f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
  drawLine(
    color = detail,
    start = Offset(30f, 76f),
    end = Offset(70f, 76f),
    strokeWidth = 2.2f,
    cap = StrokeCap.Round,
  )
}
