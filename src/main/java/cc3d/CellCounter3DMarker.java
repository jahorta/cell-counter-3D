package cc3d;

/**
 *
 * @author Kenneth Trimmer
 */
public class CellCounter3DMarker {
    private int x;
    private int y;
    private int z;
    private int[] types; 
    
    /** Creates a new instance of Marker */
    public CellCounter3DMarker(int x, int y, int z) {
        this.x=x;
        this.y=y;
        this.z=z;
        this.types = new int[10];
    	for (int i = 0; i < this.types.length; i++) {
    		this.types[i] = -1;
    	}
    }
    
    public CellCounter3DMarker(int x, int y, int z, int type) {
        this.x=x;
        this.y=y;
        this.z=z;
    	this.types = new int[10];
    	for (int i = 0; i < this.types.length; i++) {
    		this.types[i] = -1;
    	}
    	this.types[0] = type;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }

    public int getZ() {
        return z;
    }

    public void setZ(int z) {
        this.z = z;
    }
    
    public void setType(int type, int dim) {
    	this.types[dim] = type;
    }
    
    public int getType(int dim) {
    	return this.types[dim];
    }
    
    public int[] getTypes() {
    	return this.types;
    }

}