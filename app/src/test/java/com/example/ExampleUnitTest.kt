package com.example

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  private fun sq(algebraic: String): Square {
    val col = algebraic[0] - 'a'
    val row = 8 - (algebraic[1] - '0')
    return Square(row, col)
  }

  private fun emptyBoard(): MutableList<MutableList<ChessPiece?>> =
    MutableList(8) { MutableList(8) { null } }

  @Test
  fun initialPositionHas20LegalMoves() {
    val state = ChessEngine.createInitialState()
    assertEquals(20, ChessEngine.getAllLegalMoves(state).size)
  }

  @Test
  fun foolsMateTriggersCheckmate() {
    var state = ChessEngine.createInitialState()
    val moves = listOf("f2" to "f3", "e7" to "e5", "g2" to "g4", "d8" to "h4")
    for ((fromStr, toStr) in moves) {
      val legal = ChessEngine.getLegalMovesForSquare(state, sq(fromStr))
      val move = legal.first { it.to == sq(toStr) }
      state = ChessEngine.makeMove(state, move)
    }
    assertEquals(GameStatus.CHECKMATE, state.status)
    assertEquals(PieceColor.BLACK, state.winner)
  }

  @Test
  fun enPassantCaptureAndPinFiltering() {
    // Test normal en passant
    var state = ChessEngine.createInitialState()
    val setup = listOf("e2" to "e4", "a7" to "a6", "e4" to "e5", "d7" to "d5")
    for ((f, t) in setup) {
      val m = ChessEngine.getLegalMovesForSquare(state, sq(f)).first { it.to == sq(t) }
      state = ChessEngine.makeMove(state, m)
    }
    assertEquals(sq("d6"), state.enPassantTarget)
    val epMove = ChessEngine.getLegalMovesForSquare(state, sq("e5")).firstOrNull { it.to == sq("d6") }
    assertNotNull(epMove)
    assertTrue(epMove!!.isEnPassant)
    val afterEp = ChessEngine.makeMove(state, epMove)
    assertNull(afterEp.pieceAt(sq("d5")))
    assertEquals(PieceColor.WHITE, afterEp.pieceAt(sq("d6"))?.color)

    // Test illegal horizontal-pin en passant (Ka5, Pd5, Pe5 black just pushed, Rh5)
    val board = emptyBoard()
    board[3][0] = ChessPiece(PieceType.KING, PieceColor.WHITE) // a5
    board[3][3] = ChessPiece(PieceType.PAWN, PieceColor.WHITE) // d5
    board[3][4] = ChessPiece(PieceType.PAWN, PieceColor.BLACK) // e5
    board[3][7] = ChessPiece(PieceType.ROOK, PieceColor.BLACK) // h5
    board[0][4] = ChessPiece(PieceType.KING, PieceColor.BLACK) // e8
    val pinnedState =
      GameState(
        board = board.map { it.toList() },
        turn = PieceColor.WHITE,
        castlingRights = CastlingRights(false, false, false, false),
        enPassantTarget = sq("e6"),
      )
    val legalFromD5 = ChessEngine.getLegalMovesForSquare(pinnedState, sq("d5"))
    assertFalse(legalFromD5.any { it.to == sq("e6") })
  }

  @Test
  fun castlingBlockedWhenThroughCheckOrInCheck() {
    val board = emptyBoard()
    board[7][4] = ChessPiece(PieceType.KING, PieceColor.WHITE) // e1
    board[7][7] = ChessPiece(PieceType.ROOK, PieceColor.WHITE) // h1
    board[7][0] = ChessPiece(PieceType.ROOK, PieceColor.WHITE) // a1
    board[0][4] = ChessPiece(PieceType.KING, PieceColor.BLACK) // e8
    board[0][5] = ChessPiece(PieceType.ROOK, PieceColor.BLACK) // f8 attacks f1

    val state =
      GameState(
        board = board.map { it.toList() },
        turn = PieceColor.WHITE,
        castlingRights = CastlingRights(whiteKingSide = true, whiteQueenSide = true, false, false),
      )
    val kingMoves = ChessEngine.getLegalMovesForSquare(state, sq("e1"))
    // Kingside (g1) blocked because f1 is attacked, Queenside (c1) is legal
    assertFalse(kingMoves.any { it.to == sq("g1") })
    assertTrue(kingMoves.any { it.to == sq("c1") && it.isCastling })
  }

  @Test
  fun pawnPromotionProducesAllFourPieceTypes() {
    val board = emptyBoard()
    board[1][0] = ChessPiece(PieceType.PAWN, PieceColor.WHITE) // a7
    board[7][4] = ChessPiece(PieceType.KING, PieceColor.WHITE) // e1
    board[0][7] = ChessPiece(PieceType.KING, PieceColor.BLACK) // h8

    val state = GameState(board = board.map { it.toList() }, turn = PieceColor.WHITE)
    val moves = ChessEngine.getLegalMovesForSquare(state, sq("a7")).filter { it.to == sq("a8") }
    assertEquals(4, moves.size)
    val promos = moves.mapNotNull { it.promotion }.toSet()
    assertEquals(
      setOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
      promos,
    )
  }

  @Test
  fun stalemateAndInsufficientMaterialDetected() {
    // Stalemate: Black King h8, White Queen f7, White King f6 -> Black to move has 0 legal moves
    val staleBoard = emptyBoard()
    staleBoard[0][7] = ChessPiece(PieceType.KING, PieceColor.BLACK) // h8
    staleBoard[1][5] = ChessPiece(PieceType.QUEEN, PieceColor.WHITE) // f7
    staleBoard[2][5] = ChessPiece(PieceType.KING, PieceColor.WHITE) // f6
    // Play f6->f7? No, let White move Qh6->f7 to trigger stalemate
    staleBoard[1][5] = null
    staleBoard[2][6] = ChessPiece(PieceType.QUEEN, PieceColor.WHITE) // g6
    val preStale = GameState(board = staleBoard.map { it.toList() }, turn = PieceColor.WHITE)
    val qMove = ChessEngine.getLegalMovesForSquare(preStale, sq("g6")).first { it.to == sq("f7") }
    val staleState = ChessEngine.makeMove(preStale, qMove)
    assertEquals(GameStatus.STALEMATE, staleState.status)

    // Insufficient Material: K+B vs K+B same color square
    val insuffBoard = emptyBoard()
    insuffBoard[0][0] = ChessPiece(PieceType.KING, PieceColor.BLACK)
    insuffBoard[0][2] = ChessPiece(PieceType.BISHOP, PieceColor.BLACK) // c8 (light)
    insuffBoard[7][7] = ChessPiece(PieceType.KING, PieceColor.WHITE)
    insuffBoard[7][5] = ChessPiece(PieceType.BISHOP, PieceColor.WHITE) // f1 (light)
    assertTrue(ChessEngine.isInsufficientMaterial(insuffBoard.map { it.toList() }))
  }

  @Test
  fun aiFindsMateInOne() = runBlocking {
    val board = emptyBoard()
    board[0][6] = ChessPiece(PieceType.KING, PieceColor.BLACK) // g8
    board[1][5] = ChessPiece(PieceType.PAWN, PieceColor.BLACK) // f7
    board[1][6] = ChessPiece(PieceType.PAWN, PieceColor.BLACK) // g7
    board[1][7] = ChessPiece(PieceType.PAWN, PieceColor.BLACK) // h7
    board[7][4] = ChessPiece(PieceType.KING, PieceColor.WHITE) // e1
    board[3][0] = ChessPiece(PieceType.ROOK, PieceColor.WHITE) // a5 -> a8 is back-rank mate

    val state = GameState(board = board.map { it.toList() }, turn = PieceColor.WHITE)
    val best = ChessAI.findBestMove(state, AiDifficulty.CLUB)
    assertNotNull(best)
    assertEquals(sq("a5"), best!!.from)
    assertEquals(sq("a8"), best.to)
  }
}
