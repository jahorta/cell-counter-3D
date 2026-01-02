package cc3d;

import java.util.Vector;

public class CellCounter3DTypeVector extends Vector<CellCounter3DType> {

	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;
	
	public CellCounter3DTypeVector() {
		super();
	}
	
	public void addType(CellCounter3DType type) {
		add(type);
	}
	
	public int getTypeIndex(CellCounter3DType type) {
		return indexOf(type);
	}
	
	
}