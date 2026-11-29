package com.example

import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.ensureActive

enum class PieceColor {
  WHITE,
  BLACK;

  fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
}

enum class PieceType(val materialValue: Int, val centipawns: Int, val letter: String) {
  PAWN(1, 100, ""),
  KNIGHT(3, 320, "N"),
  BISHOP(3, 330, "B"),
  ROOK(5, 500, "R"),
  QUEEN(9, 900, "Q"),
  KING(0, 20000, "K"),
}

data class ChessPiece(val type: PieceType, val color: PieceColor)

data class Square(val row: Int, val col: Int) {
  fun isValid(): Boolean = row in 0..7 && col in 0..7

  fun toAlgebraic(): String = "${'a' + col}${8 - row}"
}

data class CastlingRights(
  val whiteKingSide: Boolean = true,
  val whiteQueenSide: Boolean = true,
  val blackKingSide: Boolean = true,
  val blackQueenSide: Boolean = true,
)

data class ChessMove(
  val from: Square,
  val to: Square,
  val promotion: PieceType? = null,
  val isEnPassant: Boolean = false,
  val isCastling: Boolean = false,
  val capturedPiece: ChessPiece? = null,
)

enum class GameStatus {
  ONGOING,
  CHECK,
  CHECKMATE,
  STALEMATE,
  INSUFFICIENT_MATERIAL,
}

enum class GameMode {
  VS_AI,
  PASS_AND_PLAY,
}

enum class AiDifficulty(val maxDepth: Int, val timeLimitMs: Long) {
  CASUAL(maxDepth = 2, timeLimitMs = 400L),
  CLUB(maxDepth = 3, timeLimitMs = 900L),
  MASTER(maxDepth = 4, timeLimitMs = 1500L),
}

enum class BoardPalette {
  SLATE_GREEN,
  WALNUT_WOOD,
}

data class GameState(
  val board: List<List<ChessPiece?>>,
  val turn: PieceColor = PieceColor.WHITE,
  val castlingRights: CastlingRights = CastlingRights(),
  val enPassantTarget: Square? = null,
  val halfMoveClock: Int = 0,
  val fullMoveNumber: Int = 1,
  val lastMove: ChessMove? = null,
  val capturedByWhite: List<ChessPiece> = emptyList(),
  val capturedByBlack: List<ChessPiece> = emptyList(),
  val status: GameStatus = GameStatus.ONGOING,
  val winner: PieceColor? = null,
  val inCheckKingSquare: Square? = null,
  val moveHistory: List<String> = emptyList(),
) {
  val isGameOver: Boolean
    get() =
      status == GameStatus.CHECKMATE ||
        status == GameStatus.STALEMATE ||
        status == GameStatus.INSUFFICIENT_MATERIAL

  fun pieceAt(square: Square): ChessPiece? =
    if (square.isValid()) board[square.row][square.col] else null

  fun whiteMaterialAdvantage(): Int {
    var whiteScore = 0
    var blackScore = 0
    for (r in 0..7) {
      for (c in 0..7) {
        val piece = board[r][c] ?: continue
        if (piece.color == PieceColor.WHITE) whiteScore += piece.type.materialValue
        else blackScore += piece.type.materialValue
      }
    }
    return whiteScore - blackScore
  }
}

object ChessEngine {

  fun createInitialState(): GameState {
    val backRank =
      listOf(
        PieceType.ROOK,
        PieceType.KNIGHT,
        PieceType.BISHOP,
        PieceType.QUEEN,
        PieceType.KING,
        PieceType.BISHOP,
        PieceType.KNIGHT,
        PieceType.ROOK,
      )

    val board =
      List(8) { row ->
        List(8) { col ->
          when (row) {
            0 -> ChessPiece(backRank[col], PieceColor.BLACK)
            1 -> ChessPiece(PieceType.PAWN, PieceColor.BLACK)
            6 -> ChessPiece(PieceType.PAWN, PieceColor.WHITE)
            7 -> ChessPiece(backRank[col], PieceColor.WHITE)
            else -> null
          }
        }
      }

    return GameState(board = board)
  }

  fun getLegalMovesForSquare(state: GameState, square: Square): List<ChessMove> {
    if (state.isGameOver) return emptyList()
    val piece = state.pieceAt(square) ?: return emptyList()
    if (piece.color != state.turn) return emptyList()

    val pseudoMoves = generatePseudoMovesForPiece(state.board, square, piece, state.castlingRights, state.enPassantTarget)
    return pseudoMoves.filter { move ->
      val nextBoard = applyMoveToBoard(state.board, move, piece)
      !isKingInCheck(nextBoard, piece.color)
    }
  }

  fun getAllLegalMoves(state: GameState): List<ChessMove> {
    if (state.isGameOver) return emptyList()
    val moves = mutableListOf<ChessMove>()
    for (r in 0..7) {
      for (c in 0..7) {
        val piece = state.board[r][c] ?: continue
        if (piece.color == state.turn) {
          val sq = Square(r, c)
          val pseudo = generatePseudoMovesForPiece(state.board, sq, piece, state.castlingRights, state.enPassantTarget)
          for (move in pseudo) {
            val nextBoard = applyMoveToBoard(state.board, move, piece)
            if (!isKingInCheck(nextBoard, piece.color)) {
              moves.add(move)
            }
          }
        }
      }
    }
    return moves
  }

  fun makeMove(state: GameState, move: ChessMove): GameState {
    val movingPiece = state.pieceAt(move.from) ?: return state
    val nextBoard = applyMoveToBoard(state.board, move, movingPiece)
    val nextTurn = state.turn.opposite()

    // Update castling rights
    val updatedCastling = updateCastlingRights(state.castlingRights, move, movingPiece)

    // Update en passant target square
    val nextEnPassant =
      if (movingPiece.type == PieceType.PAWN && abs(move.to.row - move.from.row) == 2) {
        Square((move.from.row + move.to.row) / 2, move.from.col)
      } else {
        null
      }

    // Track captured pieces sorted by value descending
    val captured = move.capturedPiece
    val nextCapturedByWhite =
      if (captured != null && movingPiece.color == PieceColor.WHITE) {
        (state.capturedByWhite + captured).sortedByDescending { it.type.materialValue }
      } else {
        state.capturedByWhite
      }
    val nextCapturedByBlack =
      if (captured != null && movingPiece.color == PieceColor.BLACK) {
        (state.capturedByBlack + captured).sortedByDescending { it.type.materialValue }
      } else {
        state.capturedByBlack
      }

    val nextHalfMove =
      if (movingPiece.type == PieceType.PAWN || captured != null) 0 else state.halfMoveClock + 1
    val nextFullMove =
      if (state.turn == PieceColor.BLACK) state.fullMoveNumber + 1 else state.fullMoveNumber

    // Check endgame & check status for the side now to move
    val kingSquare = findKingSquare(nextBoard, nextTurn)
    val inCheck = kingSquare != null && isSquareAttacked(nextBoard, kingSquare, state.turn)
    val opponentHasLegalMove =
      hasAnyLegalMove(nextBoard, nextTurn, updatedCastling, nextEnPassant)

    val nextStatus: GameStatus
    val winner: PieceColor?
    when {
      !opponentHasLegalMove && inCheck -> {
        nextStatus = GameStatus.CHECKMATE
        winner = state.turn
      }
      !opponentHasLegalMove && !inCheck -> {
        nextStatus = GameStatus.STALEMATE
        winner = null
      }
      isInsufficientMaterial(nextBoard) -> {
        nextStatus = GameStatus.INSUFFICIENT_MATERIAL
        winner = null
      }
      inCheck -> {
        nextStatus = GameStatus.CHECK
        winner = null
      }
      else -> {
        nextStatus = GameStatus.ONGOING
        winner = null
      }
    }

    val algebraic =
      formatAlgebraicMove(
        state = state,
        move = move,
        movingPiece = movingPiece,
        isCheck = inCheck,
        isCheckmate = nextStatus == GameStatus.CHECKMATE,
      )

    return GameState(
      board = nextBoard,
      turn = nextTurn,
      castlingRights = updatedCastling,
      enPassantTarget = nextEnPassant,
      halfMoveClock = nextHalfMove,
      fullMoveNumber = nextFullMove,
      lastMove = move,
      capturedByWhite = nextCapturedByWhite,
      capturedByBlack = nextCapturedByBlack,
      status = nextStatus,
      winner = winner,
      inCheckKingSquare = if (inCheck) kingSquare else null,
      moveHistory = state.moveHistory + algebraic,
    )
  }

  private fun formatAlgebraicMove(
    state: GameState,
    move: ChessMove,
    movingPiece: ChessPiece,
    isCheck: Boolean,
    isCheckmate: Boolean,
  ): String {
    val suffix =
      when {
        isCheckmate -> "#"
        isCheck -> "+"
        else -> ""
      }

    if (move.isCastling) {
      val castleStr = if (move.to.col == 6) "O-O" else "O-O-O"
      return "$castleStr$suffix"
    }

    val isCapture = move.capturedPiece != null
    val dest = move.to.toAlgebraic()

    if (movingPiece.type == PieceType.PAWN) {
      val promo = move.promotion?.let { "=${it.letter}" } ?: ""
      val prefix = if (isCapture) "${'a' + move.from.col}x" else ""
      return "$prefix$dest$promo$suffix"
    }

    // Disambiguation for identical piece types that can also legally reach `move.to`
    val ambiguous = mutableListOf<Square>()
    for (r in 0..7) {
      for (c in 0..7) {
        val sq = Square(r, c)
        if (sq == move.from) continue
        val other = state.board[r][c] ?: continue
        if (other == movingPiece) {
          val otherMoves = getLegalMovesForSquare(state, sq)
          if (otherMoves.any { it.to == move.to }) {
            ambiguous.add(sq)
          }
        }
      }
    }

    val disambiguation =
      when {
        ambiguous.isEmpty() -> ""
        ambiguous.none { it.col == move.from.col } -> "${'a' + move.from.col}"
        ambiguous.none { it.row == move.from.row } -> "${8 - move.from.row}"
        else -> move.from.toAlgebraic()
      }

    val captureStr = if (isCapture) "x" else ""
    return "${movingPiece.type.letter}$disambiguation$captureStr$dest$suffix"
  }

  private fun hasAnyLegalMove(
    board: List<List<ChessPiece?>>,
    turn: PieceColor,
    castlingRights: CastlingRights,
    enPassantTarget: Square?,
  ): Boolean {
    for (r in 0..7) {
      for (c in 0..7) {
        val piece = board[r][c] ?: continue
        if (piece.color != turn) continue
        val pseudo =
          generatePseudoMovesForPiece(board, Square(r, c), piece, castlingRights, enPassantTarget)
        for (move in pseudo) {
          val nextBoard = applyMoveToBoard(board, move, piece)
          if (!isKingInCheck(nextBoard, turn)) {
            return true
          }
        }
      }
    }
    return false
  }

  private fun updateCastlingRights(
    rights: CastlingRights,
    move: ChessMove,
    piece: ChessPiece,
  ): CastlingRights {
    var wks = rights.whiteKingSide
    var wqs = rights.whiteQueenSide
    var bks = rights.blackKingSide
    var bqs = rights.blackQueenSide

    if (piece.type == PieceType.KING) {
      if (piece.color == PieceColor.WHITE) {
        wks = false
        wqs = false
      } else {
        bks = false
        bqs = false
      }
    }

    if (piece.type == PieceType.ROOK) {
      when (move.from) {
        Square(7, 7) -> wks = false
        Square(7, 0) -> wqs = false
        Square(0, 7) -> bks = false
        Square(0, 0) -> bqs = false
      }
    }

    // If a rook on its home corner was captured
    when (move.to) {
      Square(7, 7) -> wks = false
      Square(7, 0) -> wqs = false
      Square(0, 7) -> bks = false
      Square(0, 0) -> bqs = false
    }

    return CastlingRights(wks, wqs, bks, bqs)
  }

  fun applyMoveToBoard(
    board: List<List<ChessPiece?>>,
    move: ChessMove,
    movingPiece: ChessPiece,
  ): List<List<ChessPiece?>> {
    val mutable = Array(8) { r -> Array(8) { c -> board[r][c] } }

    mutable[move.from.row][move.from.col] = null
    mutable[move.to.row][move.to.col] =
      if (move.promotion != null) ChessPiece(move.promotion, movingPiece.color) else movingPiece

    if (move.isEnPassant) {
      mutable[move.from.row][move.to.col] = null
    }

    if (move.isCastling) {
      val row = move.from.row
      if (move.to.col == 6) {
        mutable[row][5] = mutable[row][7]
        mutable[row][7] = null
      } else if (move.to.col == 2) {
        mutable[row][3] = mutable[row][0]
        mutable[row][0] = null
      }
    }

    return List(8) { r -> List(8) { c -> mutable[r][c] } }
  }

  fun isInsufficientMaterial(board: List<List<ChessPiece?>>): Boolean {
    val whiteMinors = mutableListOf<Pair<PieceType, Square>>()
    val blackMinors = mutableListOf<Pair<PieceType, Square>>()

    for (r in 0..7) {
      for (c in 0..7) {
        val piece = board[r][c] ?: continue
        when (piece.type) {
          PieceType.PAWN,
          PieceType.ROOK,
          PieceType.QUEEN -> return false
          PieceType.KNIGHT,
          PieceType.BISHOP -> {
            val entry = piece.type to Square(r, c)
            if (piece.color == PieceColor.WHITE) whiteMinors.add(entry)
            else blackMinors.add(entry)
          }
          PieceType.KING -> Unit
        }
      }
    }

    val totalMinors = whiteMinors.size + blackMinors.size
    if (totalMinors <= 1) {
      // K vs K, K+B vs K, K+N vs K
      return true
    }

    if (whiteMinors.size == 1 && blackMinors.size == 1) {
      val w = whiteMinors[0]
      val b = blackMinors[0]
      // K+B vs K+B on same color square
      if (w.first == PieceType.BISHOP && b.first == PieceType.BISHOP) {
        val wSquareColor = (w.second.row + w.second.col) % 2
        val bSquareColor = (b.second.row + b.second.col) % 2
        return wSquareColor == bSquareColor
      }
    }

    return false
  }

  fun findKingSquare(board: List<List<ChessPiece?>>, color: PieceColor): Square? {
    for (r in 0..7) {
      for (c in 0..7) {
        val p = board[r][c]
        if (p != null && p.type == PieceType.KING && p.color == color) {
          return Square(r, c)
        }
      }
    }
    return null
  }

  fun isKingInCheck(board: List<List<ChessPiece?>>, kingColor: PieceColor): Boolean {
    val kingSq = findKingSquare(board, kingColor) ?: return false
    return isSquareAttacked(board, kingSq, kingColor.opposite())
  }

  fun isSquareAttacked(
    board: List<List<ChessPiece?>>,
    target: Square,
    byColor: PieceColor,
  ): Boolean {
    val r = target.row
    val c = target.col

    // Pawn attacks
    val pawnSourceRow = if (byColor == PieceColor.WHITE) r + 1 else r - 1
    if (pawnSourceRow in 0..7) {
      for (dc in intArrayOf(-1, 1)) {
        val pc = c + dc
        if (pc in 0..7) {
          val p = board[pawnSourceRow][pc]
          if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
        }
      }
    }

    // Knight attacks
    for (i in 0..7) {
      val nr = r + KNIGHT_DR[i]
      val nc = c + KNIGHT_DC[i]
      if (nr in 0..7 && nc in 0..7) {
        val p = board[nr][nc]
        if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) return true
      }
    }

    // King attacks
    for (dr in -1..1) {
      for (dc in -1..1) {
        if (dr == 0 && dc == 0) continue
        val kr = r + dr
        val kc = c + dc
        if (kr in 0..7 && kc in 0..7) {
          val p = board[kr][kc]
          if (p != null && p.color == byColor && p.type == PieceType.KING) return true
        }
      }
    }

    // Diagonal rays (Bishop / Queen)
    for (i in 0..3) {
      var sr = r + DIAG_DR[i]
      var sc = c + DIAG_DC[i]
      while (sr in 0..7 && sc in 0..7) {
        val p = board[sr][sc]
        if (p != null) {
          if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) {
            return true
          }
          break
        }
        sr += DIAG_DR[i]
        sc += DIAG_DC[i]
      }
    }

    // Orthogonal rays (Rook / Queen)
    for (i in 0..3) {
      var sr = r + ORTHO_DR[i]
      var sc = c + ORTHO_DC[i]
      while (sr in 0..7 && sc in 0..7) {
        val p = board[sr][sc]
        if (p != null) {
          if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) {
            return true
          }
          break
        }
        sr += ORTHO_DR[i]
        sc += ORTHO_DC[i]
      }
    }

    return false
  }

  private fun generatePseudoMovesForPiece(
    board: List<List<ChessPiece?>>,
    from: Square,
    piece: ChessPiece,
    castlingRights: CastlingRights,
    enPassantTarget: Square?,
  ): List<ChessMove> {
    val moves = mutableListOf<ChessMove>()
    val r = from.row
    val c = from.col

    when (piece.type) {
      PieceType.PAWN -> {
        val dir = if (piece.color == PieceColor.WHITE) -1 else 1
        val startRow = if (piece.color == PieceColor.WHITE) 6 else 1
        val promoRow = if (piece.color == PieceColor.WHITE) 0 else 7

        val oneRow = r + dir
        if (oneRow in 0..7 && board[oneRow][c] == null) {
          if (oneRow == promoRow) {
            PROMOTION_TYPES.forEach { promoType ->
              moves.add(ChessMove(from, Square(oneRow, c), promotion = promoType))
            }
          } else {
            moves.add(ChessMove(from, Square(oneRow, c)))
            val twoRow = r + 2 * dir
            if (r == startRow && board[twoRow][c] == null) {
              moves.add(ChessMove(from, Square(twoRow, c)))
            }
          }
        }

        for (dc in intArrayOf(-1, 1)) {
          val nc = c + dc
          if (oneRow !in 0..7 || nc !in 0..7) continue
          val targetSq = Square(oneRow, nc)
          val targetPiece = board[oneRow][nc]
          if (targetPiece != null && targetPiece.color != piece.color) {
            if (oneRow == promoRow) {
              PROMOTION_TYPES.forEach { promoType ->
                moves.add(
                  ChessMove(
                    from = from,
                    to = targetSq,
                    promotion = promoType,
                    capturedPiece = targetPiece,
                  )
                )
              }
            } else {
              moves.add(ChessMove(from = from, to = targetSq, capturedPiece = targetPiece))
            }
          } else if (enPassantTarget == targetSq) {
            val epCaptured = board[r][nc]
            if (
              epCaptured != null &&
                epCaptured.color != piece.color &&
                epCaptured.type == PieceType.PAWN
            ) {
              moves.add(
                ChessMove(
                  from = from,
                  to = targetSq,
                  isEnPassant = true,
                  capturedPiece = epCaptured,
                )
              )
            }
          }
        }
      }
      PieceType.KNIGHT -> {
        for (i in 0..7) {
          val nr = r + KNIGHT_DR[i]
          val nc = c + KNIGHT_DC[i]
          if (nr in 0..7 && nc in 0..7) {
            val target = board[nr][nc]
            if (target == null || target.color != piece.color) {
              moves.add(ChessMove(from, Square(nr, nc), capturedPiece = target))
            }
          }
        }
      }
      PieceType.BISHOP -> addSlidingMoves(board, from, piece.color, DIAG_DR, DIAG_DC, moves)
      PieceType.ROOK -> addSlidingMoves(board, from, piece.color, ORTHO_DR, ORTHO_DC, moves)
      PieceType.QUEEN -> {
        addSlidingMoves(board, from, piece.color, DIAG_DR, DIAG_DC, moves)
        addSlidingMoves(board, from, piece.color, ORTHO_DR, ORTHO_DC, moves)
      }
      PieceType.KING -> {
        for (dr in -1..1) {
          for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = r + dr
            val nc = c + dc
            if (nr in 0..7 && nc in 0..7) {
              val target = board[nr][nc]
              if (target == null || target.color != piece.color) {
                moves.add(ChessMove(from, Square(nr, nc), capturedPiece = target))
              }
            }
          }
        }

        // Castling validation
        val homeRow = if (piece.color == PieceColor.WHITE) 7 else 0
        if (r == homeRow && c == 4 && !isSquareAttacked(board, from, piece.color.opposite())) {
          val canKingSide =
            if (piece.color == PieceColor.WHITE) castlingRights.whiteKingSide
            else castlingRights.blackKingSide
          val canQueenSide =
            if (piece.color == PieceColor.WHITE) castlingRights.whiteQueenSide
            else castlingRights.blackQueenSide

          if (canKingSide) {
            val rook = board[homeRow][7]
            if (
              rook != null &&
                rook.color == piece.color &&
                rook.type == PieceType.ROOK &&
                board[homeRow][5] == null &&
                board[homeRow][6] == null &&
                !isSquareAttacked(board, Square(homeRow, 5), piece.color.opposite()) &&
                !isSquareAttacked(board, Square(homeRow, 6), piece.color.opposite())
            ) {
              moves.add(ChessMove(from, Square(homeRow, 6), isCastling = true))
            }
          }

          if (canQueenSide) {
            val rook = board[homeRow][0]
            if (
              rook != null &&
                rook.color == piece.color &&
                rook.type == PieceType.ROOK &&
                board[homeRow][1] == null &&
                board[homeRow][2] == null &&
                board[homeRow][3] == null &&
                !isSquareAttacked(board, Square(homeRow, 3), piece.color.opposite()) &&
                !isSquareAttacked(board, Square(homeRow, 2), piece.color.opposite())
            ) {
              moves.add(ChessMove(from, Square(homeRow, 2), isCastling = true))
            }
          }
        }
      }
    }

    return moves
  }

  private fun addSlidingMoves(
    board: List<List<ChessPiece?>>,
    from: Square,
    color: PieceColor,
    drs: IntArray,
    dcs: IntArray,
    out: MutableList<ChessMove>,
  ) {
    for (i in drs.indices) {
      var nr = from.row + drs[i]
      var nc = from.col + dcs[i]
      while (nr in 0..7 && nc in 0..7) {
        val target = board[nr][nc]
        if (target == null) {
          out.add(ChessMove(from, Square(nr, nc)))
        } else {
          if (target.color != color) {
            out.add(ChessMove(from, Square(nr, nc), capturedPiece = target))
          }
          break
        }
        nr += drs[i]
        nc += dcs[i]
      }
    }
  }

  val PROMOTION_TYPES =
    listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)

  private val KNIGHT_DR = intArrayOf(-2, -2, -1, -1, 1, 1, 2, 2)
  private val KNIGHT_DC = intArrayOf(-1, 1, -2, 2, -2, 2, -1, 1)
  private val DIAG_DR = intArrayOf(-1, -1, 1, 1)
  private val DIAG_DC = intArrayOf(-1, 1, -1, 1)
  private val ORTHO_DR = intArrayOf(-1, 1, 0, 0)
  private val ORTHO_DC = intArrayOf(0, 0, -1, 1)
}

/**
 * High-speed Minimax + Alpha-Beta Pruning AI with MVV-LVA move ordering, Piece-Square Tables,
 * Quiescence Search (captures), and Iterative Deepening time budget.
 */
object ChessAI {
  private const val INF = 1_000_000
  private const val MATE_SCORE = 100_000

  suspend fun findBestMove(state: GameState, difficulty: AiDifficulty): ChessMove? {
    val legalMoves = ChessEngine.getAllLegalMoves(state)
    if (legalMoves.isEmpty()) return null
    if (legalMoves.size == 1) return legalMoves[0]

    val mutableBoard = Array(8) { r -> Array(8) { c -> state.board[r][c] } }
    val deadlineMs = System.currentTimeMillis() + difficulty.timeLimitMs
    val maximizingWhite = state.turn == PieceColor.WHITE

    var bestMove = legalMoves[0]
    val orderedRootMoves = orderMoves(legalMoves, mutableBoard)

    // Iterative deepening from depth 1 up to difficulty.maxDepth
    for (depth in 1..difficulty.maxDepth) {
      coroutineContext.ensureActive()
      var currentBestMove = orderedRootMoves[0]
      var currentBestScore = if (maximizingWhite) -INF else INF
      var alpha = -INF
      var beta = INF
      var completedDepth = true

      // Search previous best move first for maximum alpha-beta cutoffs
      val searchOrder =
        if (depth > 1) listOf(bestMove) + orderedRootMoves.filter { it != bestMove }
        else orderedRootMoves

      for (move in searchOrder) {
        if (depth > 1 && System.currentTimeMillis() > deadlineMs) {
          completedDepth = false
          break
        }
        coroutineContext.ensureActive()

        val undo = makeFastMove(mutableBoard, move)
        val nextCastling = nextCastlingRights(state.castlingRights, move, undo.movingPiece)
        val nextEp =
          if (undo.movingPiece.type == PieceType.PAWN && abs(move.to.row - move.from.row) == 2) {
            Square((move.from.row + move.to.row) / 2, move.from.col)
          } else null

        val score =
          alphaBeta(
            board = mutableBoard,
            depth = depth - 1,
            ply = 1,
            alpha = alpha,
            beta = beta,
            maximizingWhite = !maximizingWhite,
            castlingRights = nextCastling,
            enPassantTarget = nextEp,
            deadlineMs = deadlineMs,
          )
        undoFastMove(mutableBoard, move, undo)

        if (maximizingWhite) {
          if (score > currentBestScore) {
            currentBestScore = score
            currentBestMove = move
          }
          alpha = max(alpha, score)
        } else {
          if (score < currentBestScore) {
            currentBestScore = score
            currentBestMove = move
          }
          beta = min(beta, score)
        }
      }

      if (completedDepth) {
        bestMove = currentBestMove
        // Stop early if forced mate is found
        if (abs(currentBestScore) >= MATE_SCORE - 100) break
      } else {
        break
      }
    }

    return bestMove
  }

  private suspend fun alphaBeta(
    board: Array<Array<ChessPiece?>>,
    depth: Int,
    ply: Int,
    alpha: Int,
    beta: Int,
    maximizingWhite: Boolean,
    castlingRights: CastlingRights,
    enPassantTarget: Square?,
    deadlineMs: Long,
  ): Int {
    coroutineContext.ensureActive()

    val turn = if (maximizingWhite) PieceColor.WHITE else PieceColor.BLACK
    val legalMoves = generateAllLegalMovesFast(board, turn, castlingRights, enPassantTarget)

    if (legalMoves.isEmpty()) {
      return if (isKingInCheckFast(board, turn)) {
        if (maximizingWhite) -MATE_SCORE + ply else MATE_SCORE - ply
      } else {
        0 // Stalemate
      }
    }

    if (depth <= 0 || System.currentTimeMillis() > deadlineMs) {
      return quiescence(board, alpha, beta, maximizingWhite, ply)
    }

    val orderedMoves = orderMoves(legalMoves, board)
    var a = alpha
    var b = beta

    if (maximizingWhite) {
      var best = -INF
      for (move in orderedMoves) {
        val undo = makeFastMove(board, move)
        val nextCast = nextCastlingRights(castlingRights, move, undo.movingPiece)
        val nextEp =
          if (undo.movingPiece.type == PieceType.PAWN && abs(move.to.row - move.from.row) == 2) {
            Square((move.from.row + move.to.row) / 2, move.from.col)
          } else null

        val score =
          alphaBeta(board, depth - 1, ply + 1, a, b, false, nextCast, nextEp, deadlineMs)
        undoFastMove(board, move, undo)
        best = max(best, score)
        a = max(a, best)
        if (b <= a) break
      }
      return best
    } else {
      var best = INF
      for (move in orderedMoves) {
        val undo = makeFastMove(board, move)
        val nextCast = nextCastlingRights(castlingRights, move, undo.movingPiece)
        val nextEp =
          if (undo.movingPiece.type == PieceType.PAWN && abs(move.to.row - move.from.row) == 2) {
            Square((move.from.row + move.to.row) / 2, move.from.col)
          } else null

        val score =
          alphaBeta(board, depth - 1, ply + 1, a, b, true, nextCast, nextEp, deadlineMs)
        undoFastMove(board, move, undo)
        best = min(best, score)
        b = min(b, best)
        if (b <= a) break
      }
      return best
    }
  }

  private fun quiescence(
    board: Array<Array<ChessPiece?>>,
    alpha: Int,
    beta: Int,
    maximizingWhite: Boolean,
    qDepth: Int,
  ): Int {
    val standPat = evaluateBoard(board)
    if (qDepth >= 6) return standPat

    var a = alpha
    var b = beta

    if (maximizingWhite) {
      if (standPat >= b) return b
      if (a < standPat) a = standPat

      val captures =
        orderMoves(
          generateAllLegalMovesFast(
              board,
              PieceColor.WHITE,
              CastlingRights(false, false, false, false),
              null,
            )
            .filter { it.capturedPiece != null || it.promotion != null },
          board,
        )

      for (move in captures) {
        val undo = makeFastMove(board, move)
        val score = quiescence(board, a, b, false, qDepth + 1)
        undoFastMove(board, move, undo)
        if (score >= b) return b
        if (score > a) a = score
      }
      return a
    } else {
      if (standPat <= a) return a
      if (b > standPat) b = standPat

      val captures =
        orderMoves(
          generateAllLegalMovesFast(
              board,
              PieceColor.BLACK,
              CastlingRights(false, false, false, false),
              null,
            )
            .filter { it.capturedPiece != null || it.promotion != null },
          board,
        )

      for (move in captures) {
        val undo = makeFastMove(board, move)
        val score = quiescence(board, a, b, true, qDepth + 1)
        undoFastMove(board, move, undo)
        if (score <= a) return a
        if (score < b) b = score
      }
      return b
    }
  }

  private fun orderMoves(
    moves: List<ChessMove>,
    board: Array<Array<ChessPiece?>>,
  ): List<ChessMove> {
    return moves.sortedByDescending { move ->
      var score = 0
      val captured = move.capturedPiece
      val attacker = board[move.from.row][move.from.col]
      if (captured != null && attacker != null) {
        // MVV-LVA: Most Valuable Victim - Least Valuable Attacker
        score += captured.type.centipawns * 10 - attacker.type.centipawns
      }
      if (move.promotion != null) {
        score += move.promotion.centipawns + 500
      }
      if (move.isCastling) {
        score += 120
      }
      // Small center preference
      if (move.to.row in 3..4 && move.to.col in 3..4) {
        score += 15
      }
      score
    }
  }

  private data class FastUndo(
    val movingPiece: ChessPiece,
    val capturedAtTo: ChessPiece?,
    val epCaptured: ChessPiece?,
  )

  private fun makeFastMove(board: Array<Array<ChessPiece?>>, move: ChessMove): FastUndo {
    val movingPiece = board[move.from.row][move.from.col]!!
    val capturedAtTo = board[move.to.row][move.to.col]
    var epCaptured: ChessPiece? = null

    board[move.from.row][move.from.col] = null
    board[move.to.row][move.to.col] =
      if (move.promotion != null) ChessPiece(move.promotion, movingPiece.color) else movingPiece

    if (move.isEnPassant) {
      epCaptured = board[move.from.row][move.to.col]
      board[move.from.row][move.to.col] = null
    }

    if (move.isCastling) {
      val row = move.from.row
      if (move.to.col == 6) {
        board[row][5] = board[row][7]
        board[row][7] = null
      } else if (move.to.col == 2) {
        board[row][3] = board[row][0]
        board[row][0] = null
      }
    }

    return FastUndo(movingPiece, capturedAtTo, epCaptured)
  }

  private fun undoFastMove(
    board: Array<Array<ChessPiece?>>,
    move: ChessMove,
    undo: FastUndo,
  ) {
    board[move.from.row][move.from.col] = undo.movingPiece
    board[move.to.row][move.to.col] = undo.capturedAtTo

    if (move.isEnPassant) {
      board[move.from.row][move.to.col] = undo.epCaptured
    }

    if (move.isCastling) {
      val row = move.from.row
      if (move.to.col == 6) {
        board[row][7] = board[row][5]
        board[row][5] = null
      } else if (move.to.col == 2) {
        board[row][0] = board[row][3]
        board[row][3] = null
      }
    }
  }

  private fun nextCastlingRights(
    rights: CastlingRights,
    move: ChessMove,
    piece: ChessPiece,
  ): CastlingRights {
    var wks = rights.whiteKingSide
    var wqs = rights.whiteQueenSide
    var bks = rights.blackKingSide
    var bqs = rights.blackQueenSide

    if (piece.type == PieceType.KING) {
      if (piece.color == PieceColor.WHITE) {
        wks = false
        wqs = false
      } else {
        bks = false
        bqs = false
      }
    }
    if (piece.type == PieceType.ROOK) {
      when (move.from) {
        Square(7, 7) -> wks = false
        Square(7, 0) -> wqs = false
        Square(0, 7) -> bks = false
        Square(0, 0) -> bqs = false
      }
    }
    when (move.to) {
      Square(7, 7) -> wks = false
      Square(7, 0) -> wqs = false
      Square(0, 7) -> bks = false
      Square(0, 0) -> bqs = false
    }
    return CastlingRights(wks, wqs, bks, bqs)
  }

  private fun generateAllLegalMovesFast(
    board: Array<Array<ChessPiece?>>,
    turn: PieceColor,
    castlingRights: CastlingRights,
    enPassantTarget: Square?,
  ): List<ChessMove> {
    val immutableView = List(8) { r -> List(8) { c -> board[r][c] } }
    val state =
      GameState(
        board = immutableView,
        turn = turn,
        castlingRights = castlingRights,
        enPassantTarget = enPassantTarget,
      )
    return ChessEngine.getAllLegalMoves(state)
  }

  private fun isKingInCheckFast(board: Array<Array<ChessPiece?>>, color: PieceColor): Boolean {
    val immutableView = List(8) { r -> List(8) { c -> board[r][c] } }
    return ChessEngine.isKingInCheck(immutableView, color)
  }

  private fun evaluateBoard(board: Array<Array<ChessPiece?>>): Int {
    var score = 0
    var whiteBishops = 0
    var blackBishops = 0
    var nonPawnMaterial = 0

    for (r in 0..7) {
      for (c in 0..7) {
        val piece = board[r][c] ?: continue
        if (piece.type != PieceType.PAWN && piece.type != PieceType.KING) {
          nonPawnMaterial += piece.type.centipawns
        }
        if (piece.type == PieceType.BISHOP) {
          if (piece.color == PieceColor.WHITE) whiteBishops++ else blackBishops++
        }
      }
    }

    val isEndgame = nonPawnMaterial <= 2600

    for (r in 0..7) {
      for (c in 0..7) {
        val piece = board[r][c] ?: continue
        val pstRow = if (piece.color == PieceColor.WHITE) r else 7 - r
        val pstBonus =
          when (piece.type) {
            PieceType.PAWN -> PAWN_PST[pstRow][c]
            PieceType.KNIGHT -> KNIGHT_PST[pstRow][c]
            PieceType.BISHOP -> BISHOP_PST[pstRow][c]
            PieceType.ROOK -> ROOK_PST[pstRow][c]
            PieceType.QUEEN -> QUEEN_PST[pstRow][c]
            PieceType.KING -> if (isEndgame) KING_END_PST[pstRow][c] else KING_MID_PST[pstRow][c]
          }
        val pieceScore = piece.type.centipawns + pstBonus
        if (piece.color == PieceColor.WHITE) score += pieceScore else score -= pieceScore
      }
    }

    if (whiteBishops >= 2) score += 30
    if (blackBishops >= 2) score -= 30

    return score
  }

  // Piece-Square Tables (White perspective: row 0 = rank 8, row 7 = rank 1)
  private val PAWN_PST =
    arrayOf(
      intArrayOf(0, 0, 0, 0, 0, 0, 0, 0),
      intArrayOf(50, 50, 50, 50, 50, 50, 50, 50),
      intArrayOf(10, 10, 20, 30, 30, 20, 10, 10),
      intArrayOf(5, 5, 10, 27, 27, 10, 5, 5),
      intArrayOf(0, 0, 0, 24, 24, 0, 0, 0),
      intArrayOf(5, -5, -10, 0, 0, -10, -5, 5),
      intArrayOf(5, 10, 10, -22, -22, 10, 10, 5),
      intArrayOf(0, 0, 0, 0, 0, 0, 0, 0),
    )

  private val KNIGHT_PST =
    arrayOf(
      intArrayOf(-50, -40, -30, -30, -30, -30, -40, -50),
      intArrayOf(-40, -20, 0, 0, 0, 0, -20, -40),
      intArrayOf(-30, 0, 10, 15, 15, 10, 0, -30),
      intArrayOf(-30, 5, 15, 20, 20, 15, 5, -30),
      intArrayOf(-30, 0, 15, 20, 20, 15, 0, -30),
      intArrayOf(-30, 5, 10, 15, 15, 10, 5, -30),
      intArrayOf(-40, -20, 0, 5, 5, 0, -20, -40),
      intArrayOf(-50, -40, -30, -30, -30, -30, -40, -50),
    )

  private val BISHOP_PST =
    arrayOf(
      intArrayOf(-20, -10, -10, -10, -10, -10, -10, -20),
      intArrayOf(-10, 0, 0, 0, 0, 0, 0, -10),
      intArrayOf(-10, 0, 5, 10, 10, 5, 0, -10),
      intArrayOf(-10, 5, 5, 10, 10, 5, 5, -10),
      intArrayOf(-10, 0, 10, 10, 10, 10, 0, -10),
      intArrayOf(-10, 10, 10, 10, 10, 10, 10, -10),
      intArrayOf(-10, 5, 0, 0, 0, 0, 5, -10),
      intArrayOf(-20, -10, -10, -10, -10, -10, -10, -20),
    )

  private val ROOK_PST =
    arrayOf(
      intArrayOf(0, 0, 0, 0, 0, 0, 0, 0),
      intArrayOf(5, 10, 10, 10, 10, 10, 10, 5),
      intArrayOf(-5, 0, 0, 0, 0, 0, 0, -5),
      intArrayOf(-5, 0, 0, 0, 0, 0, 0, -5),
      intArrayOf(-5, 0, 0, 0, 0, 0, 0, -5),
      intArrayOf(-5, 0, 0, 0, 0, 0, 0, -5),
      intArrayOf(-5, 0, 0, 0, 0, 0, 0, -5),
      intArrayOf(0, 0, 0, 5, 5, 0, 0, 0),
    )

  private val QUEEN_PST =
    arrayOf(
      intArrayOf(-20, -10, -10, -5, -5, -10, -10, -20),
      intArrayOf(-10, 0, 0, 0, 0, 0, 0, -10),
      intArrayOf(-10, 0, 5, 5, 5, 5, 0, -10),
      intArrayOf(-5, 0, 5, 5, 5, 5, 0, -5),
      intArrayOf(0, 0, 5, 5, 5, 5, 0, -5),
      intArrayOf(-10, 5, 5, 5, 5, 5, 0, -10),
      intArrayOf(-10, 0, 5, 0, 0, 0, 0, -10),
      intArrayOf(-20, -10, -10, -5, -5, -10, -10, -20),
    )

  private val KING_MID_PST =
    arrayOf(
      intArrayOf(-30, -40, -40, -50, -50, -40, -40, -30),
      intArrayOf(-30, -40, -40, -50, -50, -40, -40, -30),
      intArrayOf(-30, -40, -40, -50, -50, -40, -40, -30),
      intArrayOf(-30, -40, -40, -50, -50, -40, -40, -30),
      intArrayOf(-20, -30, -30, -40, -40, -30, -30, -20),
      intArrayOf(-10, -20, -20, -20, -20, -20, -20, -10),
      intArrayOf(20, 20, 0, 0, 0, 0, 20, 20),
      intArrayOf(20, 30, 10, 0, 0, 10, 30, 20),
    )

  private val KING_END_PST =
    arrayOf(
      intArrayOf(-50, -40, -30, -20, -20, -30, -40, -50),
      intArrayOf(-30, -20, -10, 0, 0, -10, -20, -30),
      intArrayOf(-30, -10, 20, 30, 30, 20, -10, -30),
      intArrayOf(-30, -10, 30, 40, 40, 30, -10, -30),
      intArrayOf(-30, -10, 30, 40, 40, 30, -10, -30),
      intArrayOf(-30, -10, 20, 30, 30, 20, -10, -30),
      intArrayOf(-30, -30, 0, 0, 0, 0, -30, -30),
      intArrayOf(-50, -30, -30, -30, -30, -30, -30, -50),
    )
}
