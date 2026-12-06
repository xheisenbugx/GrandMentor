//! Move rules for the app's board, the job `web/vendor/chess.js` does for the web.
//!
//! One pure call per position change: the app sends a start FEN and the moves played so far, and
//! gets back every intermediate FEN, the SAN of each move, the legal moves of the final position
//! and its status (check, mate, stalemate, draws). Using shakmaty keeps the rules identical to the
//! server's. No state, no engine: microseconds per call, safe on the UI thread.

use std::collections::HashMap;

use gm_engine::{move_to_uci, parse_fen, san_to_move, to_fen, uci_to_move};
use serde::{Deserialize, Serialize};
use serde_json::json;
use shakmaty::san::SanPlus;
use shakmaty::zobrist::Zobrist64;
use shakmaty::{Chess, Color, EnPassantMode, Move, Position, Role};

/// Longest game we replay (bounded work per call).
const MAX_MOVES: usize = 1024;

#[derive(Deserialize, Default)]
#[serde(default)]
struct Req {
    /// Start position (`""`/`"start"` = standard).
    fen: String,
    /// Moves from `fen`, each UCI (`e2e4`, `e7e8q`) or SAN (`Nf3`, `O-O`).
    moves: Vec<String>,
}

#[derive(Serialize)]
struct MoveOut {
    uci: String,
    san: String,
    from: String,
    to: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    promotion: Option<char>,
    /// Piece moved, lowercase (`p n b r q k`).
    piece: char,
    #[serde(skip_serializing_if = "Option::is_none")]
    captured: Option<char>,
    /// chess.js-style flags: `n` normal, `c` capture, `e` en passant, `k`/`q` castling,
    /// `p` promotion, `b` double pawn push (combinable, e.g. `cp`).
    flags: String,
}

fn role_char(r: Role) -> char {
    r.char()
}

fn describe(pos: &Chess, m: &Move) -> MoveOut {
    let uci = move_to_uci(m);
    let san = SanPlus::from_move(pos.clone(), *m).to_string();
    let (from, to) = (uci[0..2].to_string(), uci[2..4].to_string());
    let mut flags = String::new();
    match m {
        Move::Castle { king, rook } => flags.push(if rook.file() > king.file() { 'k' } else { 'q' }),
        Move::EnPassant { .. } => flags.push('e'),
        Move::Normal { role, from: f, to: t, capture, promotion } => {
            if capture.is_some() {
                flags.push('c');
            }
            if promotion.is_some() {
                flags.push('p');
            }
            if *role == Role::Pawn && f.rank().distance(t.rank()) == 2 {
                flags.push('b');
            }
        }
        Move::Put { .. } => {}
    }
    if flags.is_empty() {
        flags.push('n');
    }
    MoveOut {
        san,
        from,
        to,
        promotion: m.promotion().map(role_char),
        piece: role_char(m.role()),
        captured: m.capture().map(role_char),
        flags,
        uci,
    }
}

fn key(pos: &Chess) -> u64 {
    pos.zobrist_hash::<Zobrist64>(EnPassantMode::Legal).0
}

/// `{"fen", "moves"}` → the replayed game, or `{"error"}` (with the moves that were valid so far).
pub fn position(req_json: &str) -> String {
    let req: Req = match serde_json::from_str(req_json) {
        Ok(r) => r,
        Err(e) => return json!({ "error": format!("bad request: {e}") }).to_string(),
    };
    if req.moves.len() > MAX_MOVES {
        return json!({ "error": "too many moves" }).to_string();
    }
    let mut pos = match parse_fen(&req.fen) {
        Ok(p) => p,
        Err(e) => return json!({ "error": e }).to_string(),
    };
    let start = to_fen(&pos);
    let mut played = Vec::with_capacity(req.moves.len());
    let mut fens = Vec::with_capacity(req.moves.len() + 1);
    fens.push(start.clone());
    let mut seen: HashMap<u64, u8> = HashMap::new();
    *seen.entry(key(&pos)).or_default() += 1;
    let mut error = None;
    for (i, mv) in req.moves.iter().enumerate() {
        let m = uci_to_move(&pos, mv).or_else(|_| san_to_move(&pos, mv));
        let Ok(m) = m else {
            error = Some(format!("illegal move {} at ply {}", mv.trim(), i + 1));
            break;
        };
        played.push(describe(&pos, &m));
        pos.play_unchecked(m);
        fens.push(to_fen(&pos));
        *seen.entry(key(&pos)).or_default() += 1;
    }
    let legal: Vec<MoveOut> = pos.legal_moves().iter().map(|m| describe(&pos, m)).collect();
    let checkmate = pos.is_checkmate();
    let stalemate = pos.is_stalemate();
    let insufficient = pos.is_insufficient_material();
    let threefold = seen.get(&key(&pos)).copied().unwrap_or(0) >= 3;
    let fifty = pos.halfmoves() >= 100 && !checkmate;
    let mut out = json!({
        "start_fen": start,
        "fen": fens.last().cloned().unwrap_or_default(),
        "fens": fens,
        "played": played,
        "legal": legal,
        "turn": if pos.turn() == Color::White { "w" } else { "b" },
        "check": pos.is_check(),
        "checkmate": checkmate,
        "stalemate": stalemate,
        "insufficient": insufficient,
        "threefold": threefold,
        "fifty": fifty,
        "game_over": checkmate || stalemate || insufficient || threefold || fifty,
    });
    if let Some(e) = error {
        out["error"] = json!(e);
    }
    out.to_string()
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::Value;

    fn call(fen: &str, moves: &[&str]) -> Value {
        serde_json::from_str(&position(&json!({ "fen": fen, "moves": moves }).to_string())).expect("json")
    }

    #[test]
    fn start_position_has_twenty_moves() {
        let v = call("start", &[]);
        assert_eq!(v["legal"].as_array().map(Vec::len), Some(20));
        assert_eq!(v["turn"], "w");
        assert_eq!(v["game_over"], false);
    }

    #[test]
    fn accepts_uci_and_san_and_describes_moves() {
        let v = call("", &["e2e4", "e5", "Nf3", "Nc6", "Bc4", "Nf6", "O-O"]);
        let played = v["played"].as_array().expect("played");
        assert_eq!(played.len(), 7);
        assert_eq!(played[0]["san"], "e4");
        assert_eq!(played[0]["flags"], "b");
        assert_eq!(played[6]["uci"], "e1g1");
        assert_eq!(played[6]["flags"], "k");
        assert_eq!(played[6]["piece"], "k");
        assert_eq!(v["fens"].as_array().map(Vec::len), Some(8));
        assert_eq!(v["turn"], "b");
    }

    #[test]
    fn mate_and_capture_flags() {
        let v = call("", &["f3", "e5", "g4", "Qh4#"]);
        assert_eq!(v["checkmate"], true);
        assert_eq!(v["check"], true);
        assert_eq!(v["game_over"], true);
        assert_eq!(v["played"][3]["san"], "Qh4#");
        assert!(v["legal"].as_array().is_some_and(Vec::is_empty));
        let c = call("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2", &["exd5"]);
        assert_eq!(c["played"][0]["flags"], "c");
        assert_eq!(c["played"][0]["captured"], "p");
    }

    #[test]
    fn promotion_and_en_passant() {
        let p = call("8/P6k/8/8/8/8/8/K7 w - - 0 1", &["a8=Q"]);
        assert_eq!(p["played"][0]["uci"], "a7a8q");
        assert_eq!(p["played"][0]["promotion"], "q");
        assert_eq!(p["played"][0]["flags"], "p");
        let e = call("rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3", &["e5f6"]);
        assert_eq!(e["played"][0]["flags"], "e");
    }

    #[test]
    fn draws() {
        let v = call("", &["Nf3", "Nf6", "Ng1", "Ng8", "Nf3", "Nf6", "Ng1", "Ng8"]);
        assert_eq!(v["threefold"], true);
        assert_eq!(v["game_over"], true);
        assert_eq!(call("8/8/8/8/8/8/8/K6k w - - 0 1", &[])["insufficient"], true);
        assert_eq!(call("k7/8/1Q6/8/8/8/8/K7 b - - 0 1", &[])["stalemate"], true);
        assert_eq!(call("k7/8/8/8/8/8/8/KR6 w - - 100 80", &[])["fifty"], true);
    }

    #[test]
    fn errors_keep_the_valid_prefix() {
        let v = call("", &["e4", "e4"]);
        assert!(v["error"].as_str().is_some_and(|e| e.contains("ply 2")));
        assert_eq!(v["played"].as_array().map(Vec::len), Some(1));
        assert!(call("not a fen", &[])["error"].is_string());
        assert!(serde_json::from_str::<Value>(&position("{")).expect("json")["error"].is_string());
        let many: Vec<&str> = vec!["e4"; MAX_MOVES + 1];
        assert!(call("", &many)["error"].is_string());
    }
}
