package cc3d;

import java.util.Vector;

public class CellCounter3DMarkerVector extends Vector<CellCounter3DMarker>{
	
	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;
	private int selectedMarker;
	
	public CellCounter3DMarkerVector() {
		super();
		this.selectedMarker = -1;
	}
	
	public void addMarker(CellCounter3DMarker marker) {
		add(marker);
	}
	
	public int getIndex(CellCounter3DMarker marker) {
		return indexOf(marker);
	}
	
	public void removeMarker(int n) {
		remove(n);
		if (size() == 0) {
			selectedMarker = -1;
		} else if (n <= selectedMarker) {
			selectedMarker = selectedMarker - 1;
		}
	}
	
	public void removeLastMarker() {
		if (!super.isEmpty()) {
			removeMarker(size() - 1);
		}
	}
	
	public void selectMarker(int n) {
		if (n < size()) {
			selectedMarker = n;
		}
	}
	
	public int getSelectedMarker() {
		return this.selectedMarker;
	}

}